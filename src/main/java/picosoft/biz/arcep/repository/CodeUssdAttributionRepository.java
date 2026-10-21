package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.ussd.CodeUssdAttribution;

import java.util.List;

/** Depot de CodeUssdAttribution. */
@Repository
public interface CodeUssdAttributionRepository extends JpaRepository<CodeUssdAttribution, Long> {

    /**
     * Les codes a attribuer saisis sur les AUTRES dossiers que `exclu`, avec leur
     * dossier (join fetch) pour en donner la reference sans une requete par ligne.
     */
    @Query("select a from CodeUssdAttribution a join fetch a.demandeUssd d "
         + "where a.code is not null and trim(a.code) <> '' and d.id <> :exclu")
    List<CodeUssdAttribution> findHors(@Param("exclu") Long exclu);
}
