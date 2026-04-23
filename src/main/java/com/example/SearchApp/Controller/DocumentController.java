package com.example.SearchApp.Controller;

import com.example.SearchApp.Service.DocumentService;
import com.example.SearchApp.Entity.Document;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "http://localhost:5173")
public class DocumentController {

    @Autowired
    private DocumentService service;

    @PostMapping("/upload")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file) {
        try {
            Document saved = service.uploadPdf(file);
            return ResponseEntity.ok(Map.of(
                    "id", saved.getId(),
                    "filename", saved.getFilename()
            ));
        } catch (Exception e) {
            return ResponseEntity.status(500).body("Upload failed: " + e.getMessage());
        }
    }

    @GetMapping("/search")
    public ResponseEntity<?> search(@RequestParam("q") String query) {
        return ResponseEntity.ok(service.search(query));
    }

    @GetMapping("/documents")
    public ResponseEntity<?> listAll() {
        return ResponseEntity.ok(service.listAll());
    }
    // In DocumentController.java — add this temporary endpoint
    @PostMapping("/debug-pdf")
    public Map<String, Object> debugPdf(@RequestParam("file") MultipartFile file) throws Exception {
        byte[] bytes = file.getBytes();
        PDDocument pdf = Loader.loadPDF(bytes);
        String text = new PDFTextStripper().getText(pdf);
        pdf.close();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fullText", text);
        result.put("lines", text.split("\\r?\\n"));
        result.put("totalLines", text.split("\\r?\\n").length);
        return result;
    }
}
