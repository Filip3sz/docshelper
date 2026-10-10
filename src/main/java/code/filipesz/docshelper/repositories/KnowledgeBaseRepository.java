package code.filipesz.docshelper.repositories;

import org.springframework.ai.document.Document;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class KnowledgeBaseRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public KnowledgeBaseRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Document> findChunksByFiles(List<String> files, int limit) {
        return jdbc.query("""
                SELECT content, metadata ->> 'file_name' AS file_name
                FROM vector_store
                WHERE metadata ->> 'file_name' IN (:files)
                LIMIT :limit
                """, Map.of("files", files, "limit", limit),
                (rs, rowNum) -> new Document(rs.getString("content"),
                        Map.of("file_name", rs.getString("file_name"))));
    }

    public Map<String, String> findSources() {
        return jdbc.query("""
                SELECT metadata ->> 'file_name' AS source,
                       COALESCE(MAX(metadata ->> 'note_label'), metadata ->> 'file_name') AS label
                FROM vector_store
                WHERE metadata ->> 'file_name' IS NOT NULL
                GROUP BY source
                ORDER BY source
                """, Map.of(), rs -> {
            Map<String, String> sources = new LinkedHashMap<>();
            while (rs.next()) sources.put(rs.getString("source"), rs.getString("label"));
            return sources;
        });
    }

    public boolean matchesNoteSource(String source, String hash) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM vector_store
                    WHERE metadata ->> 'file_name' = :source AND metadata ->> 'note_hash' = :hash
                )
                """, Map.of("source", source, "hash", hash), Boolean.class));
    }

    public boolean containsAllFiles(List<String> files) {
        List<String> existing = jdbc.queryForList("""
                SELECT DISTINCT metadata ->> 'file_name'
                FROM vector_store
                WHERE metadata ->> 'file_name' IN (:files)
                """, Map.of("files", files), String.class);
        return existing.size() == files.size();
    }

    public void deleteFile(String fileName) {
        jdbc.update("DELETE FROM vector_store WHERE metadata ->> 'file_name' = :fileName",
                Map.of("fileName", fileName));
    }
}
