package fi.dy.masa.servux.scheduler;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import com.google.common.collect.ImmutableList;

import net.minecraft.util.profiling.ProfilerFiller;

import fi.dy.masa.servux.Servux;

public class TaskScheduler
{
	private static final TaskScheduler INSTANCE = new TaskScheduler();
	public static TaskScheduler getInstance() { return INSTANCE; }

	private final List<ITask> tasks = new ArrayList<>();
	private final List<ITask> tasksToAdd = new ArrayList<>();
	private final Map<ITask, Long> taskStartTimes = new IdentityHashMap<>();

	private void logTaskStart(ITask task)
	{
		this.taskStartTimes.put(task, System.currentTimeMillis());
		Servux.LOGGER.info("TaskScheduler: starting task '{}'", task.getDisplayName());
	}

	private void logTaskEnd(ITask task)
	{
		final Long start = this.taskStartTimes.remove(task);

		if (start == null)
		{
			return;
		}

		Servux.LOGGER.info("TaskScheduler: task '{}' ended after {} ms", task.getDisplayName(), System.currentTimeMillis() - start);
	}

	public void scheduleTask(ITask task, int interval)
	{
		synchronized (this)
		{
			task.createTimer(interval);
			task.getTimer().setNextDelay(0);

			if (this.tasks.isEmpty())
			{
				task.init();
				this.tasks.add(task);
				this.logTaskStart(task);
			}
			else
			{
				// Adds Delay
				this.tasksToAdd.add(task);
			}
		}
	}

	public void runTasks(ProfilerFiller profiler)
	{
		profiler.push("run_tasks");
		synchronized (this)
		{
			if (this.tasks.isEmpty() == false)
			{
				for (int i = 0; i < this.tasks.size(); ++i)
				{
					boolean finished = false;
					ITask task = this.tasks.get(i);

					if (task.shouldRemove())
					{
						finished = true;
					}
					else if (task.canExecute() && task.getTimer().tick())
					{
						finished = task.execute(profiler);
					}

					if (finished)
					{
						try
						{
							task.stop();
						}
						catch (Throwable t)
						{
							fi.dy.masa.servux.Servux.LOGGER.error("TaskScheduler: error stopping task", t);
						}

						this.logTaskEnd(task);
						this.tasks.remove(i);
						--i;
					}
				}
			}

			if (this.tasksToAdd.isEmpty() == false)
			{
				this.addNewTasks();
			}
		}

		profiler.pop();
	}

	private void addNewTasks()
	{
		for (int i = 0; i < this.tasksToAdd.size(); ++i)
		{
			ITask task = this.tasksToAdd.get(i);
			task.init();
			this.tasks.add(task);
			this.logTaskStart(task);
		}

		this.tasksToAdd.clear();
	}

	public boolean hasTask(Class <? extends ITask> clazz)
	{
		synchronized (this)
		{
			for (ITask task : this.tasks)
			{
				if (clazz.equals(task.getClass()))
				{
					return true;
				}
			}

			for (ITask task : this.tasksToAdd)
			{
				if (clazz.equals(task.getClass()))
				{
					return true;
				}
			}

			return false;
		}
	}

	public ImmutableList<ITask> getAllTasks()
	{
		return ImmutableList.copyOf(this.tasks);
	}

	public boolean removeTask(ITask task)
	{
		synchronized (this)
		{
			task.stop();
			this.logTaskEnd(task);
			return this.tasks.remove(task);
		}
	}

	public void clearTasks()
	{
		synchronized (this)
		{
			for (int i = 0; i < this.tasks.size(); ++i)
			{
				ITask task = this.tasks.get(i);
				task.stop();
				this.logTaskEnd(task);
			}

			this.tasks.clear();
		}
	}
}
