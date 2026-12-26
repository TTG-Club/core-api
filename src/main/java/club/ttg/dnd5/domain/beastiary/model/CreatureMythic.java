package club.ttg.dnd5.domain.beastiary.model;

import club.ttg.dnd5.domain.beastiary.model.action.CreatureAction;
import lombok.Getter;
import lombok.Setter;

import java.util.Collection;

/**
 * Мифические действия: открываются существу после срабатывания его особенности и
 * тратят использования легендарных действий, поэтому своего счётчика у блока нет.
 */
@Getter
@Setter
public class CreatureMythic {
    /**
     * Вводный текст: когда действия становятся доступны
     */
    private String description;
    /**
     * Мифические действия
     */
    private Collection<CreatureAction> actions;
}
