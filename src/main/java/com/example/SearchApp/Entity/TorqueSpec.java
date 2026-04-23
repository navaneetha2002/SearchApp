package com.example.SearchApp.Entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "torque_specs")
public class TorqueSpec {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "model_number")
    private String modelNumber;

    @Column(name = "actuation_type")
    private String actuationType;        // e.g. "Pneumatic", "Electric", "Manual"

    @Column(name = "pressure_bar")
    private Double pressureBar;

    @Column(name = "torque_nm")
    private Double torqueNm;

    @Column(name = "torque_lbf_in")
    private Double torqueLbfIn;          // optional, nullable

    @Column(name = "source_unit")
    private String sourceUnit;           // "NM" or "LBF_IN"

    @Column(name = "vendor_name")
    private String vendorName;           // extracted from PDF / filename

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    // Link back to source document
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id")
    private Document document;

    // --- Getters & Setters ---
    public Long getId() { return id; }
    public String getModelNumber() { return modelNumber; }
    public void setModelNumber(String modelNumber) { this.modelNumber = modelNumber; }
    public String getActuationType() { return actuationType; }
    public void setActuationType(String actuationType) { this.actuationType = actuationType; }
    public Double getPressureBar() { return pressureBar; }
    public void setPressureBar(Double pressureBar) { this.pressureBar = pressureBar; }
    public Double getTorqueNm() { return torqueNm; }
    public void setTorqueNm(Double torqueNm) { this.torqueNm = torqueNm; }
    public Double getTorqueLbfIn() { return torqueLbfIn; }
    public void setTorqueLbfIn(Double torqueLbfIn) { this.torqueLbfIn = torqueLbfIn; }
    public String getSourceUnit() { return sourceUnit; }
    public void setSourceUnit(String sourceUnit) { this.sourceUnit = sourceUnit; }
    public String getVendorName() { return vendorName; }
    public void setVendorName(String vendorName) { this.vendorName = vendorName; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public Document getDocument() { return document; }
    public void setDocument(Document document) { this.document = document; }
}
