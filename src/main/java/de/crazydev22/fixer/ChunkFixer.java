package de.crazydev22.fixer;

import it.unimi.dsi.fastutil.shorts.ShortList;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.dynamic.loading.ClassReloadingStrategy;
import net.bytebuddy.matcher.ElementMatchers;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.logging.Level;
import java.util.stream.Stream;

public final class ChunkFixer extends JavaPlugin {
    private LinkedBlockingQueue<World> worlds;
    private Semaphore chunkLoads;

    public ChunkFixer() {
        ByteBuddyAgent.install();
        var buddy = new ByteBuddy();
        for (Class<?> clazz : List.of(ChunkAccess.class, ProtoChunk.class)) {
            buddy.redefine(clazz)
                    .visit(Advice.to(ChunkAccessAdvice.class).on(ElementMatchers.isMethod().and(ElementMatchers.takesArguments(ShortList.class, int.class))))
                    .make()
                    .load(clazz.getClassLoader(), ClassReloadingStrategy.fromInstalledAgent());
        }
    }

    @Override
    public void onEnable() {
        worlds = new LinkedBlockingQueue<>();
        chunkLoads = new Semaphore(256);
        Bukkit.getServer().allowPausing(this, false);
        Bukkit.getServer().setPauseWhenEmptyTime(0);

        Thread worker = new Thread(() -> {
            while (isEnabled()) {
                try {
                    World world = worlds.take();
                    try (var stream = walk(resolveRegion(world))) {
                        var regions = stream.map(Path::toFile)
                                .filter(File::isFile)
                                .filter(f -> f.getName().matches("r\\..*\\..*\\.mca"))
                                .distinct()
                                .map(this::regionCords)
                                .toList();

                        for (int i = 0; i < regions.size();) {
                            var region = regions.get(i++);
                            getLogger().info("Loading regions of world " + world.getName() + " " + i + "/" + regions.size());
                            loadChunks(world, region[0] << 5, region[1] << 5);
                        }
                        getLogger().info("Loaded regions of world " + world.getName());
                    } catch (Throwable e) {
                        getLogger().log(Level.SEVERE, "Could not load regions of world " + world.getName(), e);
                    }
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        worker.setName("ChunkFixer");
        worker.start();
    }

    private Path resolveRegion(World world) {
        return world.getWorldPath().resolve(switch (world.getEnvironment()) {
            case NETHER -> "DIM-1/region";
            case THE_END -> "DIM1/region";
            default -> "region";
        });
    }

    private Stream<Path> walk(Path path) throws IOException {
        if (!Files.isDirectory(path)) return Stream.empty();
        return Files.walk(path);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        worlds.addAll(Bukkit.getWorlds());
        sender.sendMessage("Started loading chunks...");
        return true;
    }

    private void loadChunks(World world, int x, int z) throws InterruptedException {
        for (int i = 0; i < 32; i++) {
            for (int j = 0; j < 32; j++) {
                chunkLoads.acquire();
                world.getChunkAtAsync(x + i, z + j, false)
                        .thenRun(chunkLoads::release);
            }
        }
    }

    private int[] regionCords(File file) {
        String[] name = file.getName().split("\\.");
        return new int[]{
                Integer.parseInt(name[1]),
                Integer.parseInt(name[2])
        };
    }

    private static class ChunkAccessAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        static <T extends ChunkAccess> boolean enter(@Advice.This T access, @Advice.Argument(1) int index) {
            if (index < access.getPostProcessing().length)
                return false;
            access.markUnsaved();
            return true;
        }
    }
}
