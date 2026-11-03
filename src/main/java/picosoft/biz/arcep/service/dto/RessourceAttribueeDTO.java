package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Une ressource de numerotation deja attribuee hors du dossier consulte, et qui la tient.
 *
 * Sert des la Numerotation et a l'Etude technique : avant d'attribuer un code, un MMSI,
 * un bloc ou un numero, l'agent voit s'il figure deja au registre ou sur un autre
 * dossier. L'etape et la fin du circuit disent si ce dossier a abouti -- un dossier
 * rejete apres l'etude garde sa ressource sans l'avoir recue, d'ou une information et
 * non un refus.
 *
 * `code` : la ressource elle-meme (code USSD, MMSI, bloc, numero, code ISPC).
 * `origine` : REGISTRE (inscrite a la cloture d'un dossier, avec son `statut`) ou
 * DOSSIER (saisie sur un dossier encore en cours, ou anterieur au registre).
 * `type` : le TypeRessourceNumerotation de la ressource -- un numero court peut etre
 * pris par un numero d'urgence, et l'ecran le dit.
 * `interdite` : le dossier consulte ne peut pas recevoir cette ressource, et le serveur la
 * refuse (RegistreNumerotationService.exigerRessourcesLibres). `reconduite` : il la garde,
 * car il renouvelle ou modifie l'autorisation de son titulaire.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RessourceAttribueeDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String ORIGINE_REGISTRE = "REGISTRE";
    public static final String ORIGINE_DOSSIER = "DOSSIER";

    private String code;
    private Long demandeId;
    private String reference;
    private String activityName;
    private Boolean endProcess;
    private String origine;
    private String statut;
    private String operateur;
    private String type;
    private Boolean interdite;
    private Boolean reconduite;
}
