package de.crazydev22.fixer;

import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;

public class Loader implements PluginLoader {
    @Override
    public void classloader(PluginClasspathBuilder builder) {
        var resolver = new MavenLibraryResolver();
        resolver.addDependency(new Dependency(new DefaultArtifact("net.bytebuddy:byte-buddy:1.17.8"), null));
        resolver.addDependency(new Dependency(new DefaultArtifact("net.bytebuddy:byte-buddy-agent:1.17.8"), null));

        resolver.addRepository(new RemoteRepository.Builder(
                "central",
                "default",
                MavenLibraryResolver.MAVEN_CENTRAL_DEFAULT_MIRROR
        ).build());
        builder.addLibrary(resolver);
    }
}
