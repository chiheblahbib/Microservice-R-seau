package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/** Le compte rendu d'un import au registre, ligne par ligne. */
@Getter
@Setter
@NoArgsConstructor
public class ImportRegistreDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private List<Ligne> lignes = new ArrayList<>();
    /** Lignes inscrites : zero en simulation, ou des qu'une ligne est en erreur (tout ou rien). */
    private int inseres;
    private int erreurs;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Ligne implements Serializable {

        private static final long serialVersionUID = 1L;

        /** Le rang dans la liste recue, a partir de 1. */
        private int numeroLigne;
        private String typeRessource;
        private String code;
        private boolean accepte;
        private String motif;
    }
}
