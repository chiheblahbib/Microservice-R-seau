package picosoft.biz.arcep.Workflow.DTO;

import java.time.ZonedDateTime;

/**
 * Le delai de l'etape en cours d'un dossier, calcule comme ASIDelaiDTO
 * d'homologation (AsiService.findAllDelais) : l'echeance (dueDate) de la tache
 * active, comparee a aujourd'hui.
 *
 *   - « Dans délai »   : l'echeance n'est pas depassee (daysDifference >= 0) ;
 *   - « Hors délai »   : l'echeance est depassee (daysDifference < 0) ;
 *   - « Pas de délai » : la tache active n'a pas d'echeance.
 *
 * « Terminé » n'est pas rendu ici : un dossier clos n'a plus de tache active,
 * et c'est son `endProcess` qui le dit.
 */
public class DelaiEtapeDTO {

    private String processInstanceId;
    private String activityName;
    private ZonedDateTime dueDate;
    private String delaiStatus;
    private Long daysDifference;

    public DelaiEtapeDTO(String processInstanceId, String activityName, ZonedDateTime dueDate,
                         String delaiStatus, Long daysDifference) {
        this.processInstanceId = processInstanceId;
        this.activityName = activityName;
        this.dueDate = dueDate;
        this.delaiStatus = delaiStatus;
        this.daysDifference = daysDifference;
    }

    public String getProcessInstanceId() {
        return processInstanceId;
    }

    public String getActivityName() {
        return activityName;
    }

    public ZonedDateTime getDueDate() {
        return dueDate;
    }

    public String getDelaiStatus() {
        return delaiStatus;
    }

    public Long getDaysDifference() {
        return daysDifference;
    }
}
