package com.example.SearchApp.Repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface DocumentRepository extends JpaRepository<com.example.SearchApp.Entity.Document, Long> {

    @Query(value = """
        SELECT id, filename,
               ts_headline('english', content, plainto_tsquery('english', :query)) AS snippet
        FROM documents
        WHERE tsv @@ plainto_tsquery('english', :query)
        """, nativeQuery = true)
    List<Object[]> searchDocuments(@Param("query") String query);
}