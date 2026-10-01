package picosoft.biz.arcep.client.referentiel.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** La page que rend GET /parametres du referentiel : seul `content` est lu. */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ParametresPage {
    private List<ParametreDTO> content;

    public List<ParametreDTO> getContent() {
        return content;
    }

    public void setContent(List<ParametreDTO> content) {
        this.content = content;
    }
}
