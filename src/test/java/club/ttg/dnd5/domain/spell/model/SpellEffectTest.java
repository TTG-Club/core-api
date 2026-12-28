package club.ttg.dnd5.domain.spell.model;

import club.ttg.dnd5.domain.spell.model.enums.AreaOfEffectType;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Высота области заклинания: отрицательная — 400, ноль («только по земле») и пустая — можно. */
class SpellEffectTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void negativeAreaHeightIsRejected() {
        var violations = validator.validate(effectWithAreaHeight(-5));

        assertEquals(1, violations.size());
        assertEquals("areaOfEffect.height", violations.iterator().next().getPropertyPath().toString());
    }

    @Test
    void zeroAndMissingAreaHeightAreAccepted() {
        assertTrue(validator.validate(effectWithAreaHeight(0)).isEmpty());
        assertTrue(validator.validate(effectWithAreaHeight(null)).isEmpty());
    }

    private SpellEffect effectWithAreaHeight(Integer height) {
        AreaOfEffect area = new AreaOfEffect();
        area.setType(AreaOfEffectType.CUBE);
        area.setValue1(20);
        area.setHeight(height);
        SpellEffect effect = new SpellEffect();
        effect.setAreaOfEffect(area);
        return effect;
    }
}
