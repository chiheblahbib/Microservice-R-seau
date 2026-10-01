package picosoft.biz.arcep.client.referentiel.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Une ligne de la table des parametres du referentiel (GET /parametres), par
 * exemple le code comptable des frais de dossier : type CODE_COMPTABLE, cle
 * FRAIS_DOSSIER, valeur « 24 ». Meme table que lit le front
 * (NatureFraisComptableService) pour les codes nature des fiches de facturation.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ParametreDTO {
    private Long id;
    private String cle;
    private String valeur;
    private String type;
    private String description;
    private Integer ordre;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCle() {
        return cle;
    }

    public void setCle(String cle) {
        this.cle = cle;
    }

    public String getValeur() {
        return valeur;
    }

    public void setValeur(String valeur) {
        this.valeur = valeur;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getOrdre() {
        return ordre;
    }

    public void setOrdre(Integer ordre) {
        this.ordre = ordre;
    }
}
