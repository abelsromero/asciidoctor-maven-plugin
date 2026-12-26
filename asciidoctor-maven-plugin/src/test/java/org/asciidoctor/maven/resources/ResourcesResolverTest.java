package org.asciidoctor.maven.resources;

import java.io.File;
import java.util.List;

import org.asciidoctor.maven.model.Resource;
import org.asciidoctor.maven.test.TestUtils.ResourceBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import static org.assertj.core.api.Assertions.assertThat;

class ResourcesResolverTest {

    private static final File SOURCE_DIR = new File("sources");

    @ParameterizedTest
    @NullAndEmptySource
    void should_use_source_directory_when_no_resources_are_configured(List<Resource> resources) {
        List<Resource> resolved = new ResourcesResolver("index.special", List.of()).resolve(resources, SOURCE_DIR);

        assertThat(resolved).hasSize(1);
        assertThat(resolved.get(0).getDirectory()).isEqualTo(SOURCE_DIR.getAbsolutePath());
        assertThat(resolved.get(0).getIncludes()).isEmpty();
        assertThat(resolved.get(0).getExcludes()).contains("index.special");
        assertHasDefaultExcludes(resolved.get(0));
    }

    @Test
    void should_return_copies_of_configured_resources() {
        Resource resource = new ResourceBuilder()
            .directory("images")
            .targetPath("target")
            .includes("**/*.jpg")
            .excludes("**/*.png")
            .build();

        List<Resource> resolved = new ResourcesResolver(null, List.of("ext1")).resolve(List.of(resource), SOURCE_DIR);

        assertThat(resolved).hasSize(1);
        Resource copy = resolved.get(0);
        assertThat(copy).isNotSameAs(resource);
        assertThat(copy.getDirectory()).isEqualTo("images");
        assertThat(copy.getTargetPath()).isEqualTo("target");
        assertThat(copy.getIncludes()).containsExactly("**/*.jpg");
        assertThat(copy.getExcludes()).contains("**/*.png", "**/*.ext1");
        assertHasDefaultExcludes(copy);
        assertThat(resource.getExcludes()).containsExactly("**/*.png");
    }

    @Test
    void should_not_exclude_default_patterns_that_are_included() {
        Resource resource = new ResourceBuilder()
            .directory("docs")
            .includes("**/*.adoc")
            .build();

        Resource copy = new ResourcesResolver(null, List.of()).copyWithDefaultExcludes(resource);

        assertThat(copy.getExcludes())
            .doesNotContain("**/*.adoc")
            .contains("**/*.asciidoc");
    }

    private static void assertHasDefaultExcludes(Resource resource) {
        assertThat(resource.getExcludes()).contains(
            // internal files and folders
            "**/_*.*", "**/_*", "**/.*", "**/_*/**/*.*",
            // docinfo files
            "**/docinfo.html", "**/docinfo-header.html", "**/docinfo-footer.html",
            "**/*-docinfo.html", "**/*-docinfo-header.html", "**/*-docinfo-footer.html",
            "**/docinfo.xml", "**/docinfo-header.xml", "**/docinfo-footer.xml",
            "**/*-docinfo.xml", "**/*-docinfo-header.xml", "**/*-docinfo-footer.xml",
            // AsciiDoc documents
            "**/*.adoc", "**/*.ad", "**/*.asc", "**/*.asciidoc");
    }
}
