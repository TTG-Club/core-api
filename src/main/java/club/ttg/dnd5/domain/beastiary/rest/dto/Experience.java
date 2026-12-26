package club.ttg.dnd5.domain.beastiary.rest.dto;

import club.ttg.dnd5.domain.beastiary.model.ExtraExperienceType;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Experience {
    private Long value;
    /** Дополнительный опыт; за что он — в {@link #extraType}. */
    private Long inLair;
    /** За что дополнительный опыт; не задано — в логове. */
    private ExtraExperienceType extraType;
    private String suffix;
}
