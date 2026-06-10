package fr.nocsy.mcpets.utils;

import fr.nocsy.mcpets.MCPets;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.lang.reflect.Method;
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
            folia = true;
            initFoliaReflection();
        } catch (final Exception ignored) {
        }
        IS_FOLIA = folia;
    }

    private static void initFoliaReflection() throws Exception {
        // --- Bukkit.getGlobalRegionScheduler() ---
        final Method getGlobalRegionScheduler = Bukkit.class.getMethod("getGlobalRegionScheduler");
        GLOBAL_REGION_SCHEDULER = getGlobalRegionScheduler.invoke(null);
        final Class<?> globalSchedClass = GLOBAL_REGION_SCHEDULER.getClass();

        EXECUTE_GLOBAL = globalSchedClass.getMethod("execute", Runnable.class);
        RUN_DELAYED_GLOBAL = globalSchedClass.getMethod("runDelayed", Consumer.class, long.class);
        RUN_AT_FIXED_RATE_GLOBAL = globalSchedClass.getMethod("runAtFixedRate", Consumer.class, long.class, long.class);

        // --- Bukkit.getRegionScheduler() ---
        final Method getRegionScheduler = Bukkit.class.getMethod("getRegionScheduler");
        REGION_SCHEDULER = getRegionScheduler.invoke(null);
        final Class<?> regionSchedClass = REGION_SCHEDULER.getClass();

        EXECUTE_REGION = regionSchedClass.getMethod("execute", Location.class, Runnable.class);
        RUN_DELAYED_REGION = regionSchedClass.getMethod("runDelayed", Location.class, Consumer.class, long.class);

        // --- Bukkit.getAsyncScheduler() ---
        final Method getAsyncScheduler = Bukkit.class.getMethod("getAsyncScheduler");
        ASYNC_SCHEDULER = getAsyncScheduler.invoke(null);
        final Class<?> asyncSchedClass = ASYNC_SCHEDULER.getClass();

        RUN_NOW_ASYNC = asyncSchedClass.getMethod("runNow", Consumer.class);
        RUN_AT_FIXED_RATE_ASYNC = asyncSchedClass.getMethod("runAtFixedRate", Consumer.class, long.class, long.class);

        // --- Entity#getScheduler() ---
        ENTITY_GET_SCHEDULER = Entity.class.getMethod("getScheduler");
        // We can't know the EntityScheduler class until we call it, so cache a sample
        // to discover its methods. But each call might return a different instance.
        // We'll look up the methods lazily per call — no, that's too slow.
        // Actually EntityScheduler is an interface with well-known methods.
        final Class<?> entitySchedClass = Class.forName("io.papermc.paper.threadedregions.scheduler.EntityScheduler");
        EXECUTE_ENTITY = entitySchedClass.getMethod("execute", Runnable.class, Runnable.class, long.class);
        RUN_DELAYED_ENTITY = entitySchedClass.getMethod("runDelayed", Consumer.class, Runnable.class, long.class);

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

    public static void runGlobal(final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                EXECUTE_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER, runnable);
            } catch (final Exception e) {
                fallbackRunTask(runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    public static void runGlobalLater(final Runnable runnable, final long delay) {
        if (IS_FOLIA) {
            try {
                RUN_DELAYED_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER,
                        (Consumer<Object>) task -> runnable.run(), Math.max(1, delay));
            } catch (final Exception e) {
                fallbackRunTaskLater(runnable, delay);
            }
        } else {
            Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
        }
    }

    // -------------------------------------------------------------------
    // Repeating global tasks
    // -------------------------------------------------------------------

    public static Object runTimer(final Runnable runnable, final long delay, final long period) {
        if (IS_FOLIA) {
            try {
                return RUN_AT_FIXED_RATE_GLOBAL.invoke(GLOBAL_REGION_SCHEDULER,
                        (Consumer<Object>) task -> runnable.run(), Math.max(1, delay), Math.max(1, period));
            } catch (final Exception e) {
                return fallbackRunTimer(runnable, delay, period);
            }
        } else {
            return fallbackRunTimer(runnable, delay, period);
        }
    }

    public static Object runTimerAsync(final Runnable runnable, final long delay, final long period) {
        if (IS_FOLIA) {
            try {
                return RUN_AT_FIXED_RATE_ASYNC.invoke(ASYNC_SCHEDULER,
                        (Consumer<Object>) task -> runnable.run(), Math.max(1, delay), Math.max(1, period));
            } catch (final Exception e) {
                return fallbackRunTimerAsync(runnable, delay, period);
            }
        } else {
            return fallbackRunTimerAsync(runnable, delay, period);
        }
    }

    // -------------------------------------------------------------------
    // Entity-bound tasks
    // -------------------------------------------------------------------

    public static void runEntity(final Entity entity, final Runnable runnable) {
        if (IS_FOLIA) {
            try {
                final Object entityScheduler = ENTITY_GET_SCHEDULER.invoke(entity);
                EXECUTE_ENTITY.invoke(entityScheduler, runnable, null, 1L);
            } catch (final Exception e) {
                fallbackRunTask(runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    public static void runEntityLater(final Entity entity, final Runnable runnable, final long delay) {
        if (IS_FOLIA) {
            try {
                final Object entityScheduler = ENTITY_GET_SCHEDULER.invoke(entity);
                RUN_DELAYED_ENTITY.invoke(entityScheduler,
                        (Consumer<Object>) task -> runnable.run(), null, Math.max(1, delay));
            } catch (final Exception e) {
                fallbackRunTaskLater(runnable, delay);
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
                EXECUTE_REGION.invoke(REGION_SCHEDULER, location, runnable);
            } catch (final Exception e) {
                fallbackRunTask(runnable);
            }
        } else {
            Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
        }
    }

    public static void runLocationLater(final Location location, final Runnable runnable, final long delay) {
        if (IS_FOLIA) {
            try {
                RUN_DELAYED_REGION.invoke(REGION_SCHEDULER, location,
                        (Consumer<Object>) task -> runnable.run(), Math.max(1, delay));
            } catch (final Exception e) {
                fallbackRunTaskLater(runnable, delay);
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
                RUN_NOW_ASYNC.invoke(ASYNC_SCHEDULER, (Consumer<Object>) task -> runnable.run());
            } catch (final Exception e) {
                fallbackRunTaskAsync(runnable);
            }
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(MCPets.getInstance(), runnable);
        }
    }

    // -------------------------------------------------------------------
    // Cancellation
    // -------------------------------------------------------------------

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

    // -------------------------------------------------------------------
    // Fallback helpers (non-Folia path, inlined for clarity)
    // -------------------------------------------------------------------

    private static void fallbackRunTask(final Runnable runnable) {
        Bukkit.getScheduler().runTask(MCPets.getInstance(), runnable);
    }

    private static void fallbackRunTaskLater(final Runnable runnable, final long delay) {
        Bukkit.getScheduler().runTaskLater(MCPets.getInstance(), runnable, delay);
    }

    private static void fallbackRunTaskAsync(final Runnable runnable) {
        Bukkit.getScheduler().runTaskAsynchronously(MCPets.getInstance(), runnable);
    }

    private static Object fallbackRunTimer(final Runnable runnable, final long delay, final long period) {
        return Bukkit.getScheduler().scheduleSyncRepeatingTask(MCPets.getInstance(), runnable, delay, period);
    }

    private static Object fallbackRunTimerAsync(final Runnable runnable, final long delay, final long period) {
        return Bukkit.getScheduler().scheduleAsyncRepeatingTask(MCPets.getInstance(), runnable, delay, period);
    }
}
