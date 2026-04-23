package com.example.SearchApp.Controller;

import com.example.SearchApp.Entity.Document;
import com.example.SearchApp.Entity.TorqueSpec;
import com.example.SearchApp.Repository.DocumentRepository;
import com.example.SearchApp.Repository.TorqueSpecRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/vendor")
public class VendorSearchController {

    @Autowired
    private TorqueSpecRepository torqueRepo;
    @Autowired
    private DocumentRepository docRepo;

    /**
     * GET /api/vendor/search?torqueNm=150&actuationType=Pneumatic&minBar=4&maxBar=8
     */
    @GetMapping("/search")
    public List<Map<String, Object>> searchVendors(
            @RequestParam(required = false) Double torqueNm,
            @RequestParam(required = false) String actuationType,
            @RequestParam(required = false) Double minBar,
            @RequestParam(required = false) Double maxBar
    ) {
        List<TorqueSpec> results = torqueRepo.searchWithFilters(
                actuationType, torqueNm, minBar, maxBar  // ← exact match, no tolerance
        );
        return results.stream().map(this::toResponse).collect(Collectors.toList());
    }

    /**
     * GET /api/vendor/suggestions?torqueNm=150&actuationType=Pneumatic
     */
    @GetMapping("/suggestions")
    public List<Map<String, Object>> getVendorSuggestions(
            @RequestParam(required = false) Double torqueNm,
            @RequestParam(required = false) String actuationType,
            @RequestParam(required = false) Double minBar,
            @RequestParam(required = false) Double maxBar
    ) {
        List<TorqueSpec> results = torqueRepo.searchWithFilters(
                actuationType, torqueNm, minBar, maxBar  // ← exact match, no tolerance
        );

        Map<String, List<TorqueSpec>> byVendor = results.stream()
                .collect(Collectors.groupingBy(
                        s -> s.getVendorName() != null ? s.getVendorName() : "Unknown"
                ));

        return byVendor.entrySet().stream().map(entry -> {
            Map<String, Object> vendor = new LinkedHashMap<>();
            vendor.put("vendorName", entry.getKey());
            vendor.put("matchCount", entry.getValue().size());
            vendor.put("models", entry.getValue().stream()
                    .map(this::toResponse)
                    .collect(Collectors.toList()));
            return vendor;
        }).collect(Collectors.toList());
    }

    /**
     * GET /api/vendor/{vendorName}/specs
     */
    @GetMapping("/{vendorName}/specs")
    public List<Map<String, Object>> getSpecsByVendor(@PathVariable String vendorName) {
        return torqueRepo.findByVendorNameIgnoreCase(vendorName)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    private Map<String, Object> toResponse(TorqueSpec s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id",            s.getId());
        m.put("vendorName",    s.getVendorName());
        m.put("modelNumber",   s.getModelNumber());
        m.put("actuationType", s.getActuationType());
        m.put("pressureBar",   s.getPressureBar());
        m.put("torqueNm",      s.getTorqueNm());
        m.put("torqueLbfIn",   s.getTorqueLbfIn());
        m.put("sourceUnit",    s.getSourceUnit());
        return m;
    }
    @GetMapping("/debug-text/{docId}")
    public List<String> debugDocText(@PathVariable Long docId) throws Exception {
        // Print all lines containing torque/acting/pressure/model keywords
        Document doc = docRepo.findById(docId).orElseThrow();
        String text = doc.getContent();
        String[] lines = text.split("\\r?\\n");

        List<String> relevant = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].toLowerCase();
            if (l.contains("torque") || l.contains("acting") || l.contains("spring")
                    || l.contains("rack") || l.contains("pinion") || l.contains("model")
                    || l.contains("bar") || l.contains("nm") || l.contains("pressure")) {
                relevant.add(i + ": " + lines[i]);
            }
        }
        return relevant;
    }
}