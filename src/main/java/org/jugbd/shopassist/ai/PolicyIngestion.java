package org.jugbd.shopassist.ai;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * RAG, step 1 (offline): Extract -> Transform -> Load.
 * Read the policy documents, split them into chunks, embed each chunk and store it in PGVector.
 */
@Component
public class PolicyIngestion implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PolicyIngestion.class);

    private final VectorStore vectorStore;
    private final JdbcTemplate jdbc;

    public PolicyIngestion(VectorStore vectorStore, JdbcTemplate jdbc) {
        this.vectorStore = vectorStore;
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Integer existing = jdbc.queryForObject("select count(*) from vector_store", Integer.class);
        if (existing != null && existing > 0) {
            log.info("Knowledge base already loaded ({} chunks).", existing);
            return;
        }
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:kb/*.md");
        List<Document> chunks = new ArrayList<>();
        for (Resource file : files) {
            // One Document per markdown section (heading), tagged with its source file.
            MarkdownDocumentReader reader = new MarkdownDocumentReader(file, MarkdownDocumentReaderConfig.builder()
                    .withAdditionalMetadata("source", file.getFilename())
                    .build());
            chunks.addAll(reader.get());
        }
        vectorStore.add(chunks); // embeds with nomic-embed-text, stores vectors in Postgres
        log.info("Loaded {} policy chunks from {} files into PGVector.", chunks.size(), files.length);
    }
}
