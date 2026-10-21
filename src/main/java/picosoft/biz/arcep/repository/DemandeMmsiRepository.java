package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.mmsi.DemandeMmsi;

import java.util.List;

/** Depot de DemandeMmsi. */
@Repository
public interface DemandeMmsiRepository extends JpaRepository<DemandeMmsi, Long>,
        JpaSpecificationExecutor<DemandeMmsi> {

    /** Les AUTRES dossiers que `exclu` qui portent un MMSI attribue. */
    @Query("select d from DemandeMmsi d "
         + "where d.mmsiAttribue is not null and trim(d.mmsiAttribue) <> '' and d.id <> :exclu")
    List<DemandeMmsi> findAttribuesHors(@Param("exclu") Long exclu);
}
