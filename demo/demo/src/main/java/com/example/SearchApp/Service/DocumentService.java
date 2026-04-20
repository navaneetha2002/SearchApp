package com.example.SearchApp.Service;
import com.example.SearchApp.Repository.DocumentRepository;
import com.example.SearchApp.Entity.Document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import jakarta.transaction.Transactional;
import javax.sql.rowset.serial.SerialBlob;
import java.sql.Blob;
import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Map;

@Service
public class DocumentService {

    @Autowired
    private DocumentRepository repo;

    @Transactional   // 🔥 REQUIRED for OID (very important)
    public Document uploadPdf(MultipartFile file) throws Exception {
        byte[] bytes = file.getBytes();

        // Extract text from PDF
        PDDocument pdf = Loader.loadPDF(bytes);
        String text = new PDFTextStripper().getText(pdf);
        pdf.close();

        // Convert byte[] → Blob
        Blob blob = new SerialBlob(bytes);

        Document doc = new Document();
        doc.setFilename(file.getOriginalFilename());
        doc.setFileData(blob);   // ✅ now correct
        doc.setContent(text);

        return repo.save(doc);
    }
    public List<Map<String, Object>> listAll() {
        return repo.findAll().stream()
                .map(doc -> Map.<String, Object>of(
                        "id", doc.getId(),
                        "filename", doc.getFilename(),
                        "uploadedAt", doc.getUploadedAt()
                ))
                .toList();
    }

    public List<Map<String, String>> search(String query) {
        return repo.searchDocuments(query).stream()
                .map(row -> Map.of(
                        "id",       row[0].toString(),
                        "filename", row[1].toString(),
                        "snippet",  row[2].toString()
                ))
                .toList();
    }
}