package com.example.SearchApp.Entity;

import jakarta.persistence.*;

import java.sql.Blob;
import java.time.LocalDateTime;

@Entity
@Table(name = "documents")
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String filename;
    @Lob
    @Column(name = "file_data")
    private Blob fileData;

    @Column(columnDefinition = "TEXT")
    private String content;

    private LocalDateTime uploadedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public String getFilename() { return filename; }
    public void setFilename(String filename) { this.filename = filename; }
    public Blob getFileData() { return fileData; }
    public void setFileData(Blob fileData) { this.fileData = fileData; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public LocalDateTime getUploadedAt() { return uploadedAt; }
}