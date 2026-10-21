package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.numerocourturgence.DemandeNumeroCourtUrgence;

import java.util.List;

/** Depot de DemandeNumeroCourtUrgence. */
@Repository
public interface DemandeNumeroCourtUrgenceRepository extends JpaRepository<DemandeNumeroCourtUrgence, Long>,
        JpaSpecificationExecutor<DemandeNumeroCourtUrgence> {

    /** Les AUTRES dossiers que `exclu` qui portent un numero attribue (-1 : tous). */
    @Query("select d from DemandeNumeroCourtUrgence d "
         + "where d.numeroAttribue is not null and trim(d.numeroAttribue) <> '' and d.id <> :exclu")
    List<DemandeNumeroCourtUrgence> findAttribuesHors(@Param("exclu") Long exclu);
}
