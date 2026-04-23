package com.example.SearchApp.Repository;

import com.example.SearchApp.Entity.TorqueSpec;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface TorqueSpecRepository extends JpaRepository<TorqueSpec, Long> {

    // Search by torque range
    @Query(value = """
        SELECT * FROM torque_specs
        WHERE torque_nm BETWEEN CAST(:minNm AS NUMERIC) AND CAST(:maxNm AS NUMERIC)
        ORDER BY ABS(torque_nm - CAST(:targetNm AS NUMERIC))
    """, nativeQuery = true)
    List<TorqueSpec> findByTorqueNmRange(
            @Param("minNm")    double minNm,
            @Param("maxNm")    double maxNm,
            @Param("targetNm") double targetNm
    );

    // Search by actuation type (bytea → TEXT cast)
    @Query(value = """
        SELECT * FROM torque_specs
        WHERE LOWER(actuation_type::TEXT) = LOWER(CAST(:actuationType AS TEXT))
    """, nativeQuery = true)
    List<TorqueSpec> findByActuationTypeIgnoreCase(@Param("actuationType") String actuationType);

    // Search by pressure range
    @Query(value = """
        SELECT * FROM torque_specs
        WHERE pressure_bar BETWEEN CAST(:minBar AS NUMERIC) AND CAST(:maxBar AS NUMERIC)
    """, nativeQuery = true)
    List<TorqueSpec> findByPressureRange(
            @Param("minBar") double minBar,
            @Param("maxBar") double maxBar
    );

    // Exact torque match + optional filters (primary vendor suggestion query)
    @Query(value = """
        SELECT * FROM torque_specs ts
        WHERE (:actuationType IS NULL OR LOWER(ts.actuation_type::TEXT) = LOWER(CAST(:actuationType AS TEXT)))
          AND (:torqueNm      IS NULL OR ABS(ts.torque_nm - CAST(:torqueNm AS NUMERIC)) < 0.01)
          AND (:minBar        IS NULL OR ts.pressure_bar >= CAST(:minBar AS NUMERIC))
          AND (:maxBar        IS NULL OR ts.pressure_bar <= CAST(:maxBar AS NUMERIC))
        ORDER BY ts.vendor_name::TEXT, ts.model_number::TEXT
    """, nativeQuery = true)
    List<TorqueSpec> searchWithFilters(
            @Param("actuationType") String actuationType,
            @Param("torqueNm")      Double torqueNm,
            @Param("minBar")        Double minBar,
            @Param("maxBar")        Double maxBar
    );

    // Exact torque match only
    @Query(value = """
        SELECT * FROM torque_specs
        WHERE ABS(torque_nm - CAST(:torqueNm AS NUMERIC)) < 0.01
        ORDER BY vendor_name::TEXT
    """, nativeQuery = true)
    List<TorqueSpec> findByExactTorqueNm(@Param("torqueNm") double torqueNm);

    // Find all specs for a vendor (bytea → TEXT cast)
    @Query(value = """
        SELECT * FROM torque_specs
        WHERE LOWER(vendor_name::TEXT) = LOWER(CAST(:vendorName AS TEXT))
    """, nativeQuery = true)
    List<TorqueSpec> findByVendorNameIgnoreCase(@Param("vendorName") String vendorName);
}