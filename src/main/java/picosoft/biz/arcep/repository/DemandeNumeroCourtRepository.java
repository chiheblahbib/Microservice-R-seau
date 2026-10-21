package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.numerocourt.DemandeNumeroCourt;

import java.util.List;

/** Depot de DemandeNumeroCourt. */
@Repository
public interface DemandeNumeroCourtRepository extends JpaRepository<DemandeNumeroCourt, Long>,
        JpaSpecificationExecutor<DemandeNumeroCourt> {

    /** Les AUTRES dossiers que `exclu` qui portent un numero attribue (-1 : tous). */
    @Query("select d from DemandeNumeroCourt d "
         + "where d.numeroAttribue is not null and trim(d.numeroAttribue) <> '' and d.id <> :exclu")
    List<DemandeNumeroCourt> findAttribuesHors(@Param("exclu") Long exclu);
}
