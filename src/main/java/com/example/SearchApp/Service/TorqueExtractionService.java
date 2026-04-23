package com.example.SearchApp.Service;

import com.example.SearchApp.Entity.Document;
import com.example.SearchApp.Entity.TorqueSpec;
import com.example.SearchApp.Repository.TorqueSpecRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.*;
import java.util.stream.*;

/**
 * Flexible torque extraction that handles arbitrary PDF text layouts:
 *
 *  Strategy 1 – "Inline"  : "PA32DA  12.5  18.0  24.5 ..."  (model + numbers on one line)
 *  Strategy 2 – "Block"   : numbers block, then model-name block (or vice-versa)
 *  Strategy 3 – "Labelled": explicit "Model … Torque …" column headers
 *
 * For each section the extractor:
 *   a) Finds the nearest pressure header (or synthesises a fake one so nothing is lost).
 *   b) Pairs model names with their torque rows.
 *   c) Creates one TorqueSpec per (model, pressure) pair.
 */
@Service
public class TorqueExtractionService {

    @Autowired
    private TorqueSpecRepository torqueRepo;

    // ─── Patterns ────────────────────────────────────────────────────────────

    /** A "number row": starts with a digit, contains at least two numbers. */
    private static final Pattern NUM_ROW = Pattern.compile(
            "^[\\d][\\d\\s.,/\\-]{3,}$");

    /** A model-name token: starts with a letter, contains at least one digit,
     *  not a pure sentence, max 30 chars. */
    private static final Pattern MODEL_TOKEN = Pattern.compile(
            "(?i)\\b([A-Z][A-Z0-9]{1,4}(?:[\\s\\-]?[A-Z0-9]+){0,5})\\b");

    /** Words that disqualify a line from being a model name. */
    private static final Set<String> HEADING_WORDS = new HashSet<>(Arrays.asList(
            "model","torque","acting","spring","return","double","single","air","supply",
            "pressure","series","type","note","dimension","weight","selection","feature",
            "material","principle","diagram","table","data","performance","output",
            "bar","psi","kpa","nm","lbfin","lbf","description","figure","page","rev"));

    /** Section-stop words: when we see these we know a new major section started. */
    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "dimension","weight","selection","note","feature","material",
            "principle","diagram","figure","installation","maintenance",
            "ordering","accessories","option"));

    // ─── Public entry point ──────────────────────────────────────────────────

    public List<TorqueSpec> extractAndSave(String pdfText, String filename, Document document) {
        String vendor = guessVendor(filename);
        String[] lines = pdfText.split("\\r?\\n");

        System.out.println("=== Extracting: " + filename + " | Vendor: " + vendor
                + " | lines: " + lines.length + " ===");

        // Normalise lines: strip weird unicode / ligatures / extra spaces
        for (int i = 0; i < lines.length; i++) {
            lines[i] = normaliseLine(lines[i]);
        }

        List<TorqueSpec> results = new ArrayList<>();

        // Walk through every line and trigger on any torque-section heading
        for (int i = 0; i < lines.length; i++) {
            String lower = lines[i].toLowerCase();
            String actType = detectActuationType(lower);
            if (actType == null) continue;

            System.out.println("  → Section '" + actType + "' at line " + i + ": " + lines[i].trim());

            // Find pressures within ±15 lines of the heading
            int[] pressurePos = findNearestPressureRow(lines, i, 15);
            double[] pressures = pressurePos != null ? pressurePos[0] == -1 ? null
                                                       : parsePressures(lines[pressurePos[0]]) : null;
            int dataStart = (pressurePos != null && pressurePos[0] != -1)
                    ? pressurePos[0] + 1 : i + 1;

            System.out.println("    pressures: " + Arrays.toString(pressures)
                    + "  dataStart=" + dataStart);

            // Collect data lines until a stop
            List<String> block = collectBlock(lines, dataStart, 60);

            // Try all three strategies in order; take whichever yields specs
            List<TorqueSpec> sectionSpecs = new ArrayList<>();

            sectionSpecs.addAll(strategyInline(block, pressures, actType, vendor, document));
            if (sectionSpecs.isEmpty())
                sectionSpecs.addAll(strategyBlock(block, pressures, actType, vendor, document));
            if (sectionSpecs.isEmpty())
                sectionSpecs.addAll(strategyLabelled(block, pressures, actType, vendor, document));

            // Last resort: if we have numbers but no pressure header, store raw max torque
            if (sectionSpecs.isEmpty()) {
                sectionSpecs.addAll(strategyFallback(block, actType, vendor, document));
            }

            System.out.println("    extracted " + sectionSpecs.size() + " specs from this section");
            results.addAll(sectionSpecs);

            // Skip past the block we just consumed
            i = dataStart + block.size();
        }

        // De-duplicate by (vendor, model, actuation, pressure)
        results = deduplicate(results);

        System.out.println("Total specs extracted: " + results.size());
        if (results.isEmpty())
            System.out.println("⚠️  No specs extracted from: " + filename);

        return torqueRepo.saveAll(results);
    }

    // ─── Strategy 1: Inline  "PA32DA  12.5  18.0  24.5" ─────────────────────

    private List<TorqueSpec> strategyInline(List<String> block, double[] pressures,
                                            String actType, String vendor, Document doc) {
        List<TorqueSpec> results = new ArrayList<>();
        // Pattern: optional leading model token, then ≥2 numbers
        Pattern p = Pattern.compile(
                "(?i)^([A-Z][A-Z0-9\\-\\s]{1,20})\\s{2,}([\\d.,\\s/]+)$");

        for (String line : block) {
            Matcher m = p.matcher(line.trim());
            if (!m.matches()) continue;
            String model = m.group(1).trim();
            if (!looksLikeModel(model)) continue;
            double[] nums = parseNumbers(m.group(2));
            if (nums.length < 1) continue;

            if (pressures != null && pressures.length >= 1) {
                results.addAll(buildSpecs(model, nums, pressures, actType, vendor, doc));
            } else {
                results.add(buildSingleSpec(model,
                        Arrays.stream(nums).max().orElse(nums[0]), actType, vendor, doc));
            }
        }
        return results;
    }

    // ─── Strategy 2: Block  (separate number rows + model rows) ──────────────

    private List<TorqueSpec> strategyBlock(List<String> block, double[] pressures,
                                           String actType, String vendor, Document doc) {
        List<TorqueSpec> results = new ArrayList<>();

        List<String>   modelRows  = new ArrayList<>();
        List<double[]> numberRows = new ArrayList<>();

        for (String line : block) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (isNumberRow(t)) {
                double[] nums = parseNumbers(t);
                if (nums.length >= 1) numberRows.add(nums);
            } else if (looksLikeModel(t)) {
                modelRows.add(t);
            }
        }

        if (modelRows.isEmpty() || numberRows.isEmpty()) return results;

        // Try 1-to-1 pairing
        int count = Math.min(modelRows.size(), numberRows.size());
        for (int r = 0; r < count; r++) {
            String model = modelRows.get(r);
            double[] nums = numberRows.get(r);
            if (pressures != null && pressures.length >= 1) {
                results.addAll(buildSpecs(model, nums, pressures, actType, vendor, doc));
            } else {
                results.add(buildSingleSpec(model,
                        Arrays.stream(nums).max().orElse(nums[0]), actType, vendor, doc));
            }
        }
        return results;
    }

    // ─── Strategy 3: Labelled columns ────────────────────────────────────────
    // Handles tables like:
    //   Model    2 bar   4 bar   6 bar
    //   VT040    12      24      36

    private List<TorqueSpec> strategyLabelled(List<String> block, double[] pressures,
                                              String actType, String vendor, Document doc) {
        List<TorqueSpec> results = new ArrayList<>();

        // Find a header row that contains "model" or "size"
        int headerIdx = -1;
        for (int i = 0; i < block.size(); i++) {
            String lower = block.get(i).toLowerCase();
            if (lower.contains("model") || lower.contains("size")) {
                headerIdx = i;
                break;
            }
        }
        if (headerIdx == -1) return results;

        // Try to extract pressure values from the header row itself
        double[] colPressures = pressures;
        if (colPressures == null) {
            double[] fromHeader = parsePressures(block.get(headerIdx));
            if (fromHeader != null && fromHeader.length >= 1) colPressures = fromHeader;
        }

        for (int i = headerIdx + 1; i < block.size(); i++) {
            String line = block.get(i).trim();
            if (line.isEmpty()) continue;
            // Each data row starts with a model token
            String[] parts = line.split("\\s{2,}|\\t");
            if (parts.length < 2) continue;
            String model = parts[0].trim();
            if (!looksLikeModel(model)) continue;

            // Remaining parts should be numbers
            double[] nums = parseNumbers(
                    Arrays.stream(parts, 1, parts.length).collect(Collectors.joining(" ")));
            if (nums.length < 1) continue;

            if (colPressures != null && colPressures.length >= 1) {
                results.addAll(buildSpecs(model, nums, colPressures, actType, vendor, doc));
            } else {
                results.add(buildSingleSpec(model,
                        Arrays.stream(nums).max().orElse(nums[0]), actType, vendor, doc));
            }
        }
        return results;
    }

    // ─── Strategy 4: Fallback — store max torque when no pressure context ─────

    private List<TorqueSpec> strategyFallback(List<String> block,
                                              String actType, String vendor, Document doc) {
        List<TorqueSpec> results = new ArrayList<>();
        String lastModel = null;

        for (String line : block) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (looksLikeModel(t)) {
                lastModel = t;
            } else if (isNumberRow(t) && lastModel != null) {
                double[] nums = parseNumbers(t);
                if (nums.length >= 1) {
                    double torque = Arrays.stream(nums).max().orElse(nums[0]);
                    results.add(buildSingleSpec(lastModel, torque, actType, vendor, doc));
                    lastModel = null; // reset so we don't double-count
                }
            }
        }
        return results;
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    /** Detect actuation type from a line; return null if not a torque section heading. */
    private String detectActuationType(String lower) {
        boolean hasTorque = lower.contains("torque") || lower.contains("nm")
                || lower.contains("output") || lower.contains("performance");
        boolean isDA = lower.contains("double") || lower.contains("double acting")
                || lower.contains("da ");
        boolean isSR = lower.contains("spring") || lower.contains("single acting")
                || lower.contains("spring return") || lower.contains("sr ");
        if (isDA && hasTorque) return "Double Acting";
        if (isSR && (hasTorque || lower.contains("spring"))) return "Spring Return";
        // Looser: if line has "torque" and some actuation word nearby
        if (hasTorque && (lower.contains("air") || lower.contains("pneumatic")
                || lower.contains("actuator"))) return "Double Acting"; // default
        return null;
    }

    /**
     * Search lines[start-range .. start+range] for a pressure header row.
     * Returns int[]{lineIndex} or null.
     */
    private int[] findNearestPressureRow(String[] lines, int anchor, int radius) {
        int best = -1;
        int bestDist = Integer.MAX_VALUE;
        for (int i = Math.max(0, anchor - radius / 2);
             i < Math.min(lines.length, anchor + radius); i++) {
            double[] p = parsePressures(lines[i].trim());
            if (p != null && p.length >= 2) {
                int dist = Math.abs(i - anchor);
                if (dist < bestDist) { bestDist = dist; best = i; }
            }
        }
        return best == -1 ? null : new int[]{best};
    }

    /**
     * Try to parse a pressure row from a line.
     * Accepts lines like "2  3  4  5  6", "2.5 4 5 6 7 8",
     * "Air Supply (bar) 2 3 4 5 6", "40 60 80 100 (psi)" etc.
     * Returns null if the line doesn't look like a pressure header.
     */
    private double[] parsePressures(String line) {
        // Remove common label words
        String cleaned = line
                .replaceAll("(?i)(air|supply|unit|bar|barg|pressure|psi|kpa|mpa|:|\\.)", " ")
                .replaceAll("[()\\[\\]]", " ")
                .trim();
        if (!cleaned.matches("[\\d.,\\s]+")) return null;
        String[] tokens = cleaned.trim().split("\\s+");
        if (tokens.length < 2) return null;

        List<Double> vals = new ArrayList<>();
        for (String t : tokens) {
            try {
                double v = Double.parseDouble(t.replace(',', '.'));
                // Accept bar range 1–20 or psi range 20–300 (will normalise later)
                if (v > 0 && v <= 300) vals.add(v);
            } catch (NumberFormatException ignored) {}
        }
        if (vals.size() < 2) return null;

        // Must be (roughly) ascending
        int ascCount = 0;
        for (int i = 1; i < vals.size(); i++)
            if (vals.get(i) >= vals.get(i - 1)) ascCount++;
        if (ascCount < vals.size() - 2) return null; // allow 1 anomaly

        // If values look like PSI (all > 20), convert to bar
        boolean isPsi = vals.stream().allMatch(v -> v > 20);
        if (isPsi) vals = vals.stream().map(v -> Math.round(v / 14.504 * 10.0) / 10.0)
                .collect(Collectors.toList());

        return vals.stream().mapToDouble(Double::doubleValue).toArray();
    }

    /** Collect non-empty lines from dataStart until a stop word or too many blanks. */
    private List<String> collectBlock(String[] lines, int dataStart, int maxLines) {
        List<String> block = new ArrayList<>();
        int blanks = 0;
        for (int j = dataStart; j < Math.min(lines.length, dataStart + maxLines); j++) {
            String dl = lines[j].trim();
            if (dl.isEmpty()) { blanks++; if (blanks > 3) break; continue; }
            blanks = 0;
            if (isStopLine(dl) && block.size() > 3) break;
            block.add(dl);
        }
        return block;
    }

    private boolean isStopLine(String line) {
        String lower = line.toLowerCase();
        for (String w : STOP_WORDS) if (lower.contains(w)) return true;
        return false;
    }

    private boolean isNumberRow(String line) {
        if (line.isEmpty()) return false;
        return NUM_ROW.matcher(line).matches() && line.split("\\s+").length >= 2;
    }

    /**
     * Decide if a string looks like a model/part number.
     * Must: start with letter, contain a digit, be ≤30 chars, not be a heading word.
     */
    private boolean looksLikeModel(String s) {
        if (s == null || s.isEmpty() || s.length() > 30) return false;
        if (!s.matches(".*\\d.*")) return false;                      // needs a digit
        if (s.matches("^[\\d.,\\s/]+$")) return false;                // not pure numbers
        String lower = s.toLowerCase();
        for (String hw : HEADING_WORDS) if (lower.contains(hw)) return false;
        // Must start with a letter
        return s.matches("(?i)^[A-Z][A-Z0-9\\s\\-/]{1,28}$");
    }

    private double[] parseNumbers(String s) {
        String[] tokens = s.trim().split("[\\s,/]+");
        List<Double> nums = new ArrayList<>();
        for (String t : tokens) {
            try {
                String clean = t.replaceAll("[^\\d.]", "");
                if (clean.isEmpty()) continue;
                double v = Double.parseDouble(clean);
                if (v > 0) nums.add(v);
            } catch (NumberFormatException ignored) {}
        }
        return nums.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private List<TorqueSpec> buildSpecs(String model, double[] numbers, double[] pressures,
                                        String actType, String vendor, Document doc) {
        List<TorqueSpec> results = new ArrayList<>();
        int count = Math.min(pressures.length, numbers.length);
        for (int c = 0; c < count; c++) {
            if (numbers[c] <= 0) continue;
            TorqueSpec spec = new TorqueSpec();
            spec.setVendorName(vendor);
            spec.setDocument(doc);
            spec.setModelNumber(model);
            spec.setActuationType(actType);
            spec.setPressureBar(pressures[c]);
            spec.setTorqueNm(numbers[c]);
            spec.setSourceUnit("NM");
            results.add(spec);
        }
        return results;
    }

    private TorqueSpec buildSingleSpec(String model, double torque,
                                       String actType, String vendor, Document doc) {
        TorqueSpec spec = new TorqueSpec();
        spec.setVendorName(vendor);
        spec.setDocument(doc);
        spec.setModelNumber(model);
        spec.setActuationType(actType);
        spec.setTorqueNm(torque);
        spec.setSourceUnit("NM");
        return spec;
    }

    /** Remove duplicate (vendor+model+actuation+pressure) specs; keep highest torque. */
    private List<TorqueSpec> deduplicate(List<TorqueSpec> specs) {
        Map<String, TorqueSpec> map = new LinkedHashMap<>();
        for (TorqueSpec s : specs) {
            String key = s.getVendorName() + "|" + s.getModelNumber()
                    + "|" + s.getActuationType() + "|" + s.getPressureBar();
            map.merge(key, s, (a, b) ->
                    a.getTorqueNm() >= b.getTorqueNm() ? a : b);
        }
        return new ArrayList<>(map.values());
    }

    /**
     * Normalise a PDF text line:
     *  - replace ligatures (ﬁ ﬂ fl fi) with ascii equivalents
     *  - collapse multiple spaces
     *  - strip control chars
     */
    private String normaliseLine(String line) {
        if (line == null) return "";
        return line
                .replace('\ufb01', 'f').replace('\ufb02', 'f') // ﬁ ﬂ
                .replace("\ufb01", "fi").replace("\ufb02", "fl")
                .replaceAll("[\\p{Cntrl}&&[^\\n\\r\\t]]", "")
                .replaceAll("\\s{2,}", "  ")
                .trim();
    }

    private String guessVendor(String filename) {
        if (filename == null) return "Unknown";
        String base = filename.replaceAll("(?i)\\.pdf$", "").trim();
        return base.split("[_\\-\\s]+")[0];
    }
}
