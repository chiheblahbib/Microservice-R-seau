package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.installateur.VehiculeAffecte;

/** Depot de VehiculeAffecte. */
@Repository
public interface VehiculeAffecteRepository extends JpaRepository<VehiculeAffecte, Long>,
        JpaSpecificationExecutor<VehiculeAffecte> {
}
