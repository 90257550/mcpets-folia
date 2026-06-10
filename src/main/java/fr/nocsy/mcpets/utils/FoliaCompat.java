package fr.nocsy.mcpets.utils;

import fr.nocsy.mcpets.MCPets;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Zero-dependency Folia / non-Folia scheduler compatibility layer.
 * <p>
 * All Folia-specific API calls are made via reflection so that the plugin
 * compiles against any Paper / Spigot API version. The standard Bukkit
 * scheduler is used as the fallback on non-Folia servers.
 * </p>
 */
@SuppressWarnings({"deprecation", "unchecked"})
public final class FoliaCompat {

    private static final boolean IS_FOLIA;

    // Cached reflection handles — populated only when IS_FOLIA is true
    private static Object GLOBAL_REGION_SCHEDULER;
    private static Object REGION_SCHEDULER;
    private static Object ASYNC_SCHEDULER;
    private static Method EXECUTE_GLOBAL;
    private static Method RUN_GLOBAL;
    private static Method RUN_DELAYED_GLOBAL;
    private static Method RUN_AT_FIXED_RATE_GLOBAL;
    private static Method EXECUTE_REGION;
    private static Method RUN_DELAYED_REGION;
    private static Method RUN_NOW_ASYNC;
    private static Method RUN_AT_FIXED_RATE_ASYNC;
    private static Method ENTITY_GET_SCHEDULER;
    private static Method EXECUTE_ENTITY;
    private static Method RUN_DELAYED_ENTITY;
    private static Method SCHEDULED_TASK_CANCEL;
    private static Method BUKKIT_TASK_CANCEL;

    static {
        boolean folia = false;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            initFoliaReflection();
            folia = true;
        } catch (final Exception ignored) {
        }
        IS_FOLIA = folia;
    }

    private static void initFoliaReflection() throws Exception {
        final Class<?> pluginClass = Class.forName("org.bukkit.plugin.Plugin");

        // --- Bukkit.getGlobalRegionScheduler() ---
        // GlobalRegionScheduler methods (all take Plugin as first arg):
        //   void execute(Plugin, Runnable)
        //   ScheduledTask run(Plugin, Consumer<ScheduledTask>)
        //   ScheduledTask runDelayed(Plugin, Consumer<ScheduledTask>, long delayTicks)
        //   ScheduledTask runAtFixedRate(Plugin, Consumer<ScheduledTask>, long initialDelayTicks, long periodTicks)
        final Method getGlobalRegionScheduler = Bukkit.class.getMethod("getGlobalRegionScheduler");
        GLOBAL_REGION_SCHEDULER = getGlobalRegionScheduler.invoke(null);
        final Class<?> globalSchedClass = GLOBAL_REGION_SCHEDULER.getClass();

        EXECUTE_GLOBAL = globalSchedClass.getMethod("execute", pluginClass, Runnable.class);
        RUN_GLOBAL = globalSchedClass.getMethod("run", pluginClass, Consumer.class);
        RUN_DELAYED_GLOBAL = globalSchedClass.getMethod("runDelayed", pluginClass, Consumer.class, long.class);
        RUN_AT_FIXED_RATE_GLOBAL = globalSchedClass.getMethod("runAtFixedRate", pluginClass, Consumer.class, long.class, long.class);

        // --- Bukkit.getRegionScheduler() ---
        // RegionScheduler methods (all take Plugin + Location):
        //   void execute(Plugin, Location, Runnable)
        //   ScheduledTask runDelayed(Plugin, Location, Consumer<ScheduledTask>, long delayTicks)
        final Method getRegionScheduler = Bukkit.class.getMethod("getRegionScheduler");
        REGION_SCHEDULER = getRegionScheduler.invoke(null);
        final Class<?> regionSchedClass = REGION_SCHEDULER.getClass();

        EXECUTE_REGION = regionSchedClass.getMethod("execute", pluginClass, Location.class, Runnable.class);
        RUN_DELAYED_REGION = regionSchedClass.getMethod("runDelayed", pluginClass, Location.class, Consumer.class, long.class);

        // --- Bukkit.getAsyncScheduler() ---
        // AsyncScheduler methods:
        //   ScheduledTask runNow(Plugin, Consumer<ScheduledTask>)
        //   ScheduledTask runAtFixedRate(Plugin, Consumer<ScheduledTask>,
        //       long initialDelay, long period, TimeUnit unit)
        final Method getAsyncScheduler = Bukkit.class.getMethod("getAsyncScheduler");
        ASYNC_SCHEDULER = getAsyncScheduler.invoke(null);
        final Class<?> asyncSchedClass = ASYNC_SCHEDULER.getClass();

        RUN_NOW_ASYNC = asyncSchedClass.getMethod("runNow", pluginClass, Consumer.class);
        RUN_AT_FIXED_RATE_ASYNC = asyncSchedClass.getMethod("runAtFixedRate",
                pluginClass, Consumer.class, long.class, long.class, TimeUnit.class);

        // --- Entity#getScheduler() ---
        // EntityScheduler methods:
        //   ScheduledTask execute(Plugin, Runnable, Runnable retired, long delay)
        //   ScheduledTask runDelayed(Plugin, Consumer<ScheduledTask>, Runnable retired, long delayTicks)
        ENTITY_GET_SCHEDULER = Entity.class.getMethod("getScheduler");
        final Class<?> entitySchedClass = Class.forName("io.papermc.paper.threadedregions.scheduler.EntityScheduler");
        EXECUTE_ENTITY = entitySchedClass.getMethod("execute", pluginClass, Runnable.class, Runnable.class, long.class);
        RUN_DELAYED_ENTITY = entitySchedClass.getMethod("runDelayed", pluginClass, Consumer.class, Runnable.class, long.class);

        // --- Cancellation ---
        final Class<?> scheduledTaskClass = Class.forName("io.papermc.paper.threadedregions.scheduler.ScheduledTask");
        SCHEDULED_TASK_CANCEL = scheduledTaskClass.getMethod("cancel");

        BUKKIT_TASK_CANCEL = Class.forName("org.bukkit.scheduler.BukkitTask").getMethod("cancel");
    }

    private FoliaCompat() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static boolean isFolia() {
        return IS_FOLIA;
    }

    // -------------------------------------------------------------------
    // Global (main-thread) tasks
    // -------------------------------------------------------------------

    /** Execute on the global region scheduler (or main thread on non-Folia). */
    public static void runGlobal(final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                EXECUTE_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER, MCPets.getInstance(), runnable);
            } catch (final Exception e) {
                Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    /** Execute on the global region scheduler after {@code delay} ticks. */
    public static void runGlobalLater(final Runnable runnable, final long delay) {
        if (IS_FOLIA) {
            try {
                RUN_DELAYED_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER, MCPets.getInstance(),
                        (Consumer<Object>) task -> runnable.run(), Math.max(1, delay));
            } catch (final Exception e) {
                Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
            }
        } else {
            Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
        }
    }

    /** Run a persistent task via the global region scheduler's {@code run} (no auto-repeat, just starts). */
    public static void runGlobalTask(final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                RUN_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER, MCPets.getInstance(),
                        (Consumer<Object>) task -> runnable.run());
            } catch (final Exception e) {
                Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    // -------------------------------------------------------------------
    // Repeating tasks (tick-based, for GlobalRegionScheduler or BukkitScheduler)
    // -------------------------------------------------------------------

    /**
     * Schedule a repeating sync task using ticks.
     *
     * @return handle for {@link #cancel(Object)}
     */
    public static Object runTimer(final Runnable runnable, final long delayTicks, final long periodTicks) {
        if (IS_FOLIA) {
            try {
                return RUN_AT_FIXED_RATE_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER, MCPets.getInstance(),
                        (Consumer<Object>) task -> runnable.run(),
                        Math.max(1, delayTicks), Math.max(1, periodTicks));
            } catch (final Exception e) {
                return Bukkit.getScheduler().scheduleSyncRepeatingTask(
                        MCPets.getInstance(), runnable, delayTicks, periodTicks);
            }
        } else {
            return Bukkit.getScheduler().scheduleSyncRepeatingTask(
                    MCPets.getInstance(), runnable, delayTicks, periodTicks);
        }
    }

    /**
     * Schedule a repeating async task using {@link TimeUnit#SECONDS}.
     * <p>
     * The Folia AsyncScheduler accepts time units rather than raw ticks.
     * </p>
     *
     * @return handle for {@link #cancel(Object)}
     */
    public static Object runTimerAsync(final Runnable runnable,
                                        final long initialDelaySec, final long periodSec) {
        if (IS_FOLIA) {
            try {
                return RUN_AT_FIXED_RATE_ASYNC.invoke(ASYNC_SCHEDULER, MCPets.getInstance(),
                        (Consumer<Object>) task -> runnable.run(),
                        Math.max(1, initialDelaySec), Math.max(1, periodSec), TimeUnit.SECONDS);
            } catch (final Exception e) {
                // Fallback: old Bukkit async repeating task (tick-based, convert seconds → ticks)
                final long delayTicks = initialDelaySec * 20L;
                final long periodTicks = periodSec * 20L;
                return Bukkit.getScheduler().scheduleAsyncRepeatingTask(
                        MCPets.getInstance(), runnable, delayTicks, periodTicks);
            }
        } else {
            // Legacy Bukkit: scheduleAsyncRepeatingTask uses ticks
            final long delayTicks = initialDelaySec * 20L;
            final long periodTicks = periodSec * 20L;
            return Bukkit.getScheduler().scheduleAsyncRepeatingTask(
                    MCPets.getInstance(), runnable, delayTicks, periodTicks);
        }
    }

    // -------------------------------------------------------------------
    // Entity-bound tasks
    // -------------------------------------------------------------------

    public static void runEntity(final Entity entity, final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                final Object entityScheduler = ENTITY_GET_SCHEDULER.invoke(entity);
                EXECUTE_ENTITY.invoke(entityScheduler, MCPets.getInstance(), runnable, null, 1L);
            } catch (final Exception e) {
                Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    public static void runEntityLater(final Entity entity, final Runnable runnable, final long delay) {
        if (IS_FOLIA) {
            try {
                final Object entityScheduler = ENTITY_GET_SCHEDULER.invoke(entity);
                RUN_DELAYED_ENTITY.invoke(entityScheduler, MCPets.getInstance(),
                        (Consumer<Object>) task -> runnable.run(), null, Math.max(1, delay));
            } catch (final Exception e) {
                Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
            }
        } else {
            Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
        }
    }

    // -------------------------------------------------------------------
    // Location-bound tasks
    // -------------------------------------------------------------------

    public static void runLocation(final Location location, final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                EXECUTE_REGION.invoke(REGION_SCHEDULER, MCPets.getInstance(), location, runnable);
            } catch (final Exception e) {
                Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    public static void runLocationLater(final Location location, final Runnable runnable, final long delay) {
        if (IS_FOLIA) {
            try {
                RUN_DELAYED_REGION.invoke(REGION_SCHEDULER, MCPets.getInstance(), location,
                        (Consumer<Object>) task -> runnable.run(), Math.max(1, delay));
            } catch (final Exception e) {
                Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
            }
        } else {
            Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
        }
    }

    // -------------------------------------------------------------------
    // Async tasks
    // -------------------------------------------------------------------

    public static void runAsync(final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                RUN_NOW_ASYNC.invoke(ASYNC_SCHEDULER, MCPets.getInstance(),
                        (Consumer<Object>) task -> runnable.run());
            } catch (final Exception e) {
                Bukkit.getScheduler().runTaskAsynchronously(MCPets.getInstance(), runnable);
            }
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(MCPets.getInstance(), runnable);
        }
    }

    // -------------------------------------------------------------------
    // Cancellation
    // -------------------------------------------------------------------

    /**
     * Cancel a task handle returned by {@link #runTimer} or {@link #runTimerAsync}.
     * Safe to call with {@code null}.
     */
    public static void cancel(final Object taskHandle) {
        if (taskHandle == null)
            return;
        try {
            SCHEDULED_TASK_CANCEL.invoke(taskHandle);
        } catch (final Exception e1) {
            try {
                BUKKIT_TASK_CANCEL.invoke(taskHandle);
            } catch (final Exception ignored) {
            }
        }
    }
}
