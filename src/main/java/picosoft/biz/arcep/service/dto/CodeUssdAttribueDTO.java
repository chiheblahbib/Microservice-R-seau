package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Un code USSD deja attribue par l'ARCEP, et le dossier qui le porte.
 *
 * Sert des la Numerotation et a l'Etude technique : avant d'attribuer un code, le
 * technicien voit s'il figure deja au registre ou sur un autre dossier. L'etape et la
 * fin du circuit disent si ce dossier a abouti -- un dossier rejete apres l'etude garde
 * son code attribue sans l'avoir recu, d'ou une information et non un refus.
 *
 * `origine` : REGISTRE (code inscrit a la cloture d'un dossier, avec son `statut`) ou
 * DOSSIER (code saisi sur un dossier encore en cours, ou anterieur au registre).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CodeUssdAttribueDTO implements Serializable {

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
}
