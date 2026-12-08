package me.rexsystems.rexranks.util;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class Schedulers {
    private final Plugin plugin;
    private final boolean folia;
    private final Executor sync;
    private final ExecutorService async;

    public Schedulers(Plugin plugin) {
        this.plugin = plugin;
        this.folia = detectFolia();
        this.sync = this::runSync;
        // Own pool, not the Bukkit async scheduler: Paper only starts async tasks on the next tick,
        // so a main-thread join() on a storage future would wait forever.
        AtomicInteger count = new AtomicInteger();
        this.async = Executors.newFixedThreadPool(2, task -> {
            Thread thread = new Thread(task, "RexRanks-IO-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    public static boolean detectFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    public boolean isFolia() {
        return folia;
    }

    public Executor sync() {
        return sync;
    }

    public Executor async() {
        return async;
    }

    public void shutdown() {
        async.shutdown();
        try {
            if (!async.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Storage tasks still running after 10s; abandoning them.");
                async.shutdownNow();
            }
        } catch (InterruptedException e) {
            async.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void runSync(Runnable task) {
        if (folia) {
            Bukkit.getGlobalRegionScheduler().execute(plugin, task);
        } else if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public void runAsync(Runnable task) {
        if (folia) {
            Bukkit.getAsyncScheduler().runNow(plugin, t -> task.run());
        } else {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
        }
    }

    public void runLater(Runnable task, long ticks) {
        long ms = ticks * 50L;
        if (folia) {
            Bukkit.getGlobalRegionScheduler().runDelayed(plugin, t -> task.run(), Math.max(1, ticks));
        } else {
            Bukkit.getScheduler().runTaskLater(plugin, task, ticks);
        }
    }

    public void runLaterAsync(Runnable task, long ticks) {
        if (folia) {
            Bukkit.getAsyncScheduler().runDelayed(plugin, t -> task.run(), Math.max(1, ticks) * 50L, TimeUnit.MILLISECONDS);
        } else {
            Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, task, ticks);
        }
    }

    public void runRepeatingAsync(Runnable task, long delayTicks, long periodTicks) {
        if (folia) {
            Bukkit.getAsyncScheduler().runAtFixedRate(plugin, t -> task.run(),
                    Math.max(1, delayTicks) * 50L, Math.max(1, periodTicks) * 50L, TimeUnit.MILLISECONDS);
        } else {
            Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delayTicks, periodTicks);
        }
    }

    public void runOnEntity(Entity entity, Runnable task) {
        if (folia) {
            entity.getScheduler().run(plugin, t -> task.run(), null);
        } else {
            runSync(task);
        }
    }
}
