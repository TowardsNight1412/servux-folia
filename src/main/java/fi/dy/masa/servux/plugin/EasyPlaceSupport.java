package fi.dy.masa.servux.plugin;

import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.craftbukkit.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import fi.dy.masa.servux.Servux;
import fi.dy.masa.servux.dataproviders.ServuxConfigProvider;
import fi.dy.masa.servux.util.PlacementHandler;

/**
 * Server side implementation of "Easy Place" (Litematica / Tweakeroo).
 * <p>
 * The client encodes the desired block state into the fractional X coordinate of the
 * {@code ServerboundUseItemOn} hit vector (Servux protocol V3). Vanilla rejects such a hit
 * because it lies outside the target block, so we rewrite the hit to a valid location and
 * let vanilla place the block; the encoded state is then applied in {@link BlockPlaceEvent}.
 */
public final class EasyPlaceSupport implements Listener
{
    private static final String HANDLER_NAME = "servux_easy_place";
    private static final long MAX_AGE_MS = 3000L;
    private static final int MAX_PENDING = 32;

    private record Pending(BlockPos clicked, Direction side, Vec3 hit, InteractionHand hand, long time) {}

    /**
     * Per-player bounded FIFO. Netty delivers packets on the connection thread while
     * BlockPlaceEvent runs on the region thread; a single slot loses corrections when
     * several packets are in flight. A bounded queue keeps the correction for each packet
     * and is cleared when the player quits.
     */
    private static final Map<UUID, Deque<Pending>> PENDING = new ConcurrentHashMap<>();

    /** Install the packet handler on a joining player's connection. */
    public static void attach(ServerPlayer player)
    {
        PENDING.remove(player.getUUID());

        try
        {
            final Connection connection = player.connection != null ? player.connection.connection : null;

            if (connection == null || connection.channel == null)
            {
                return;
            }

            final ChannelPipeline pipeline = connection.channel.pipeline();

            if (pipeline.get(HANDLER_NAME) != null)
            {
                return;
            }

            final ChannelHandlerContext context = pipeline.context(connection);

            if (context == null)
            {
                return;
            }

            pipeline.addBefore(context.name(), HANDLER_NAME, new Handler(player));
        }
        catch (Throwable t)
        {
            Servux.LOGGER.warn("EasyPlace: failed to attach packet handler: {}", t.toString());
        }
    }

    private static final class Handler extends ChannelInboundHandlerAdapter
    {
        private final ServerPlayer player;

        private Handler(ServerPlayer player)
        {
            this.player = player;
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception
        {
            if (msg instanceof ServerboundUseItemOnPacket packet)
            {
                try
                {
                    if (this.intercept(packet))
                    {
                        final BlockHitResult hit = packet.hitResult();
                        final BlockPos pos = hit.getBlockPos();
                        final Vec3 loc = hit.getLocation();

                        // Keep the client's Y/Z within the clicked block; only X carries the
                        // V3 protocol value. Clamping Y preserves the top/bottom hit used by
                        // vanilla placement instead of forcing every block to the centre.
                        final double y = Math.max(pos.getY(), Math.min(pos.getY() + 1.0D, loc.y));
                        final double z = Math.max(pos.getZ(), Math.min(pos.getZ() + 1.0D, loc.z));
                        final BlockHitResult valid = new BlockHitResult(
                                new Vec3(pos.getX() + 0.5D, y, z),
                                hit.getDirection(), pos, hit.isInside());

                        ctx.fireChannelRead(new ServerboundUseItemOnPacket(
                                packet.hand(), valid, packet.sequence(), packet.timestamp()));
                        return;
                    }
                }
                catch (Throwable t)
                {
                    Servux.debugLog("EasyPlace: packet intercept failed: {}", t.toString());
                }
            }

            ctx.fireChannelRead(msg);
        }

        private boolean intercept(ServerboundUseItemOnPacket packet)
        {
            final BlockHitResult hit = packet.hitResult();
            final BlockPos clicked = hit.getBlockPos();
            final BlockPos relative = clicked.relative(hit.getDirection());
            final Vec3 loc = hit.getLocation();

            // Litematica encodes hitVec.x relative to the target placement position
            // (clicked.relative(side) for normal placement, or clicked itself when
            // placing into air/replacing). Detect both bases instead of only clicked.
            final double dxClicked = loc.x - (double) clicked.getX();
            final double dxRelative = loc.x - (double) relative.getX();
            final boolean isEasyPlace = dxClicked >= 1.9999D
                    || (dxRelative >= 1.9999D && dxClicked >= 0.9999D);

            if (!isEasyPlace || !ServuxConfigProvider.INSTANCE.hasPermission_EasyPlace(this.player))
            {
                return false;
            }

            enqueue(this.player.getUUID(), new Pending(
                    clicked, hit.getDirection(), loc, packet.hand(), System.currentTimeMillis()));
            return true;
        }
    }

    private static void enqueue(UUID playerId, Pending pending)
    {
        final Deque<Pending> queue = PENDING.computeIfAbsent(playerId, ignored -> new ConcurrentLinkedDeque<>());
        final long now = pending.time();

        Pending head;
        while ((head = queue.peekFirst()) != null && now - head.time() > MAX_AGE_MS)
        {
            queue.pollFirst();
        }

        while (queue.size() >= MAX_PENDING)
        {
            queue.pollFirst();
        }

        queue.addLast(pending);
    }

    private static Pending takePending(UUID playerId, BlockPos placed)
    {
        final Deque<Pending> queue = PENDING.get(playerId);

        if (queue == null)
        {
            return null;
        }

        final long now = System.currentTimeMillis();
        final Iterator<Pending> iterator = queue.iterator();
        Pending result = null;

        while (iterator.hasNext())
        {
            final Pending pending = iterator.next();

            if (now - pending.time() > MAX_AGE_MS)
            {
                iterator.remove();
                continue;
            }

            if (result == null && (placed.equals(pending.clicked())
                    || placed.equals(pending.clicked().relative(pending.side()))))
            {
                iterator.remove();
                result = pending;
            }
        }

        return result;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onBlockPlace(BlockPlaceEvent event)
    {
        final Player bukkitPlayer = event.getPlayer();
        final UUID playerId = bukkitPlayer.getUniqueId();
        final BlockPos placed = new BlockPos(event.getBlockPlaced().getX(),
                event.getBlockPlaced().getY(), event.getBlockPlaced().getZ());

        final Pending pending = takePending(playerId, placed);

        if (pending == null || event.isCancelled())
        {
            return;
        }

        try
        {
            final ServerPlayer player = ((CraftPlayer) bukkitPlayer).getHandle();
            final ItemStack stack = CraftItemStack.asNMSCopy(event.getItemInHand());

            if (stack == null || !(stack.getItem() instanceof BlockItem blockItem))
            {
                return;
            }

            final BlockState placedState = player.level().getBlockState(placed);

            if (placedState.getBlock() != blockItem.getBlock())
            {
                return;
            }

            final BlockHitResult hit = new BlockHitResult(
                    pending.hit(), pending.side(), pending.clicked(), false);
            final BlockPlaceContext ctx = new BlockPlaceContext(player, pending.hand(), stack, hit);

            // Use the actual placed position and actual world state. Recomputing
            // stateOrig from pending.hit() after placement is wrong: vanilla placed with
            // the rewritten hit and the location may already be non-replaceable.
            final PlacementHandler.UseContext useCtx = new PlacementHandler.UseContext(
                    player.level(), placed, pending.side(), pending.hit(),
                    player, pending.hand(), ctx);
            // The placement hit uses the packet's clicked block as its X base when the
            // client sends a valid target block position (e.g. click-adjacent mode), while
            // survival validation must check the actual placed position.
            final BlockState corrected = PlacementHandler.applyPlacementProtocolV3(
                    placedState, useCtx, pending.clicked());

            if (corrected != null && !corrected.equals(placedState))
            {
                player.level().setBlock(placed, corrected, 3);
            }
        }
        catch (Throwable t)
        {
            Servux.LOGGER.warn("EasyPlace: failed to apply placement state: {}", t.toString());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event)
    {
        PENDING.remove(event.getPlayer().getUniqueId());
    }
}
