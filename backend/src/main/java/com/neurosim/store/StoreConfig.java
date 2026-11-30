package com.neurosim.store;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** One local SQLite file (WAL mode, so reads never wait for a write). No pool needed: SQLite connections are cheap. */
@Configuration
public class StoreConfig {
    @Bean
    public DataSource dataSource(@Value("${neurosim.db.path:data/neurosim.db}") String path) throws IOException {
        Path file = Path.of(path).toAbsolutePath();
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        SQLiteConfig cfg = new SQLiteConfig();
        cfg.setJournalMode(SQLiteConfig.JournalMode.WAL);
        cfg.setBusyTimeout(5000);
        cfg.enforceForeignKeys(true);
        SQLiteDataSource ds = new SQLiteDataSource(cfg);
        ds.setUrl("jdbc:sqlite:" + file);
        return ds;
    }
}
