package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.ussd.CodeUssd;

import java.util.List;

/** Depot de CodeUssd. */
@Repository
public interface CodeUssdRepository extends JpaRepository<CodeUssd, Long>,
        JpaSpecificationExecutor<CodeUssd> {

    /**
     * Les codes que l'ARCEP a deja attribues sur les AUTRES dossiers que `exclu`.
     *
     * Le dossier lui-meme est ecarte : ses propres codes attribues ne sont pas un
     * conflit avec lui-meme. Le dossier est charge avec le code (join fetch) pour
     * en donner la reference sans une requete par ligne.
     */
    @Query("select c from CodeUssd c join fetch c.demandeUssd d "
         + "where c.codeAttribue is not null and trim(c.codeAttribue) <> '' and d.id <> :exclu")
    List<CodeUssd> findAttribuesHors(@Param("exclu") Long exclu);
}
