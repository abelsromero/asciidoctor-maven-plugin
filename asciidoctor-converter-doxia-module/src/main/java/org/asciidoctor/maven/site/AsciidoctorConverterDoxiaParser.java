package org.asciidoctor.maven.site;

import javax.inject.Inject;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import org.apache.maven.doxia.parser.AbstractTextParser;
import org.apache.maven.doxia.parser.ParseException;
import org.apache.maven.doxia.parser.Parser;
import org.apache.maven.doxia.parser.ParserContext;
import org.apache.maven.doxia.sink.Sink;
import org.apache.maven.doxia.siterenderer.sink.SiteRendererSink;
import org.apache.maven.project.MavenProject;
import org.asciidoctor.Asciidoctor;
import org.asciidoctor.Attributes;
import org.asciidoctor.Options;
import org.asciidoctor.OptionsBuilder;
import org.asciidoctor.maven.commons.StringUtils;
import org.asciidoctor.maven.log.LogHandler;
import org.asciidoctor.maven.log.LogRecordsProcessors;
import org.asciidoctor.maven.log.MemoryLogHandler;
import org.asciidoctor.maven.site.SiteConverterDecorator.Result;
import org.codehaus.plexus.component.annotations.Component;
import org.codehaus.plexus.util.IOUtil;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This class is used by <a href="https://maven.apache.org/doxia/overview.html">the Doxia framework</a>
 * to handle the actual parsing of the AsciiDoc input files into HTML to be consumed/wrapped
 * by the Maven site generation process
 * (see <a href="https://maven.apache.org/plugins/maven-site-plugin/">maven-site-plugin</a>).
 *
 * @author jdlee
 * @author mojavelinux
 */
@Component(role = Parser.class, hint = AsciidoctorConverterDoxiaParser.ROLE_HINT)
public class AsciidoctorConverterDoxiaParser extends AbstractTextParser {

    /**
     * The role hint for the {@link AsciidoctorConverterDoxiaParser} Plexus component.
     */
    static final String ROLE_HINT = "asciidoc";

    private static final Logger logger = LoggerFactory.getLogger(AsciidoctorConverterDoxiaParser.class);

    private final MavenProject mavenProject;
    private final SiteConversionConfigurationParser siteConfigParser;
    private final LogHandlerFactory logHandlerFactory;
    private final SiteConverterDecorator siteConverter;

    @Inject
    public AsciidoctorConverterDoxiaParser(MavenProject mavenProject,
                                           SiteConversionConfigurationParser siteConfigParser,
                                           LogHandlerFactory logHandlerFactory,
                                           SiteConverterDecorator siteConverter) {
        this.mavenProject = mavenProject;
        this.siteConfigParser = siteConfigParser;
        this.logHandlerFactory = logHandlerFactory;
        this.siteConverter = siteConverter;
    }

    // TODO we should be able to remove this
    @Override
    public void parse(Reader reader, Sink sink, String reference) throws ParseException {
        System.out.println("Still required");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void parse(ParserContext context, Reader reader, Sink sink) throws ParseException {
        String reference = context.getReference();
        Optional<Path> sourceFile = context.getSourceFile();

        final SiteConversionConfiguration conversionConfig = siteConfigParser.processAsciiDocConfig(mavenProject, ROLE_HINT);
        final Xpp3Dom asciidocConfig = conversionConfig.getAsciidocConfig();
        final File siteDirectory = conversionConfig.getSiteBaseDir();

        // Doxia handles a single instance of this class and invokes it multiple times.
        // We need to ensure certain elements are initialized only once to avoid errors.
        // Note, this cannot be done in the constructor because mavenProjectProvider in set after construction.
        // And overriding init and other methods form parent classes does not work.
        // Close the instance after parsing to release its JRuby runtime, since a new one is created for every document.
        try (Asciidoctor asciidoctor = Asciidoctor.Factory.create()) {
            for (String require : conversionConfig.getRequires()) {
                requireLibrary(asciidoctor, require);
            }

            final LogHandler logHandler = logHandlerFactory.getConfiguration(asciidocConfig);
            final MemoryLogHandler memoryLogHandler = logHandlerFactory.create(asciidoctor, siteDirectory, logger);

            try {
                final Options originalOptions = conversionConfig.getOptions();
                OptionsBuilder builder = Options.builder();
                for (Map.Entry<String, Object> entry : originalOptions.map().entrySet()) {
                    builder.option(entry.getKey(), entry.getValue());
                }
                // don't do to_file, because we need to embbed it
//                builder.option(Options.TO_DIR, context.getOutputDirectory().get().toAbsolutePath().toString());
                builder.toFile(false);

                Path path = context.getOutputDirectory().get();
                String other = context.getOutputName().get();
                String completePath = path.resolve(other).toAbsolutePath().getParent().toString();
                builder.attributes(Attributes.builder()
                        .attribute("imagesoutdir", completePath)
                    .build());
                Options copy = builder.build();

                final Result headerMetadata = siteConverter.process(asciidoctor, sourceFile.get(), copy);

                try {
                    // process log messages according to mojo configuration
                    if (!memoryLogHandler.isEmpty()) {
                        logger.info("Issues found in: {}", reference);
                        if (logHandler.getOutputToConsole() && StringUtils.isNotBlank(reference)) {
                            memoryLogHandler.processAll();
                        }
                        new LogRecordsProcessors(logHandler, siteDirectory, logger::error)
                            .processLogRecords(memoryLogHandler);
                    }
                } catch (Exception exception) {
                    throw new ParseException(exception.getMessage(), exception);
                }

                new HeadParser(sink)
                    .parse(headerMetadata.getHeaderMetadata());

                sink.rawText(headerMetadata.getHtml());
            } finally {
                asciidoctor.unregisterLogHandler(memoryLogHandler);
            }
        }
    }

    private void requireLibrary(Asciidoctor asciidoctor, String require) {
        if (!(require = require.trim()).isEmpty()) {
            try {
                asciidoctor.requireLibrary(require);
            } catch (Exception ex) {
                logger.error(ex.getLocalizedMessage());
            }
        }
    }

}
