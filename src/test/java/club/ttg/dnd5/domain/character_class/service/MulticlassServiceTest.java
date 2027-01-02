package club.ttg.dnd5.domain.character_class.service;

import club.ttg.dnd5.domain.character_class.model.CasterType;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.model.ClassFeature;
import club.ttg.dnd5.domain.character_class.model.ClassResourceRecovery;
import club.ttg.dnd5.domain.character_class.model.ClassTableColumn;
import club.ttg.dnd5.domain.character_class.model.ClassTableItem;
import club.ttg.dnd5.domain.character_class.model.MulticlassProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponProficiency;
import club.ttg.dnd5.domain.character_class.model.WeaponPropertyFilter;
import club.ttg.dnd5.domain.common.dictionary.WeaponGroup;
import club.ttg.dnd5.domain.item.model.weapon.Property;
import club.ttg.dnd5.domain.character_class.repository.ClassRepository;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureDto;
import club.ttg.dnd5.domain.character_class.rest.dto.MulticlassInfo;
import club.ttg.dnd5.domain.character_class.rest.dto.MulticlassResponse;
import club.ttg.dnd5.domain.character_class.rest.mapper.ClassFeatureMapper;
import club.ttg.dnd5.domain.character_class.rest.mapper.MulticlassMapper;
import club.ttg.dnd5.domain.common.dictionary.Ability;
import club.ttg.dnd5.domain.common.dictionary.Delimiter;
import club.ttg.dnd5.domain.common.dictionary.Dice;
import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import club.ttg.dnd5.domain.common.rest.dto.MulticlassDto;
import club.ttg.dnd5.domain.common.rest.dto.MulticlassLevelEntry;
import club.ttg.dnd5.domain.common.rest.dto.MulticlassRequest;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MulticlassServiceTest {
    private final ClassRepository classRepository = mock(ClassRepository.class);
    private final MulticlassMapper multiclassMapper = mock(MulticlassMapper.class);
    private final ClassFeatureMapper classFeatureMapper = mock(ClassFeatureMapper.class);
    private final MulticlassService service = new MulticlassService(
            classRepository,
            multiclassMapper,
            classFeatureMapper,
            mock(ClassFeatureOptionSourceResolver.class)
    );

    @Test
    void getMulticlassMergesWeaponProficiencyWhenStartingClassHasNone() {
        CharacterClass mainClass = characterClass("main");
        mainClass.setWeaponProficiency(null);

        CharacterClass addedClass = characterClass("added");
        MulticlassProficiency multiclassProficiency = new MulticlassProficiency();
        multiclassProficiency.setWeapon(new WeaponProficiency(Set.of(WeaponCategory.SIMPLE_MELEE), null));
        addedClass.setMulticlassProficiency(multiclassProficiency);

        MulticlassRequest request = new MulticlassRequest();
        request.setUrl("main");
        request.setLevel(1);
        MulticlassDto addedClassRequest = new MulticlassDto();
        addedClassRequest.setUrl("added");
        addedClassRequest.setLevel(1);
        request.setClasses(List.of(addedClassRequest));

        when(classRepository.findById("main")).thenReturn(Optional.of(mainClass));
        when(classRepository.findById("added")).thenReturn(Optional.of(addedClass));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(new MulticlassResponse());

        service.getMulticlass(request);

        ArgumentCaptor<CharacterClass> captor = ArgumentCaptor.forClass(CharacterClass.class);
        verify(multiclassMapper).toMulticlassResponse(captor.capture());
        assertTrue(captor.getValue().getWeaponProficiency().getCategory().contains(WeaponCategory.SIMPLE_MELEE));
    }

    @Test
    void requirementsIncludeStartingClassAndRespectDelimiter() {
        givenClass("wizard", null, Ability.INTELLIGENCE);
        givenClass("paladin", Delimiter.AND, Ability.STRENGTH, Ability.CHARISMA);
        givenClass("fighter", Delimiter.OR, Ability.STRENGTH, Ability.DEXTERITY);

        assertEquals("Интеллект 13, Сила 13 и Харизма 13", requirementsFor("wizard", "paladin"));
        assertEquals("Сила 13 или Ловкость 13, Интеллект 13", requirementsFor("fighter", "wizard"));
    }

    @Test
    void requirementsAreNotRepeatedAndAreEmptyForSingleClass() {
        givenClass("sorcerer", null, Ability.CHARISMA);
        givenClass("warlock", null, Ability.CHARISMA);

        assertEquals("Харизма 13", requirementsFor("sorcerer", "warlock"));
        assertEquals("", requirementsFor("sorcerer"));
    }

    @Test
    void primaryCharacteristicsUseDelimiterOfStartingClass() {
        MulticlassMapper mapper = Mappers.getMapper(MulticlassMapper.class);
        CharacterClass paladin = characterClass("paladin");
        paladin.setPrimaryCharacteristics(new LinkedHashSet<>(List.of(Ability.STRENGTH, Ability.CHARISMA)));

        paladin.setDelimiterPrimary(Delimiter.AND);
        assertEquals("Сила и Харизма", mapper.toPrimaryCharacteristics(paladin));
        paladin.setDelimiterPrimary(Delimiter.OR);
        assertEquals("Сила или Харизма", mapper.toPrimaryCharacteristics(paladin));
    }

    private void givenClass(String url, Delimiter delimiter, Ability... abilities) {
        CharacterClass characterClass = characterClass(url);
        characterClass.setPrimaryCharacteristics(new LinkedHashSet<>(Arrays.asList(abilities)));
        characterClass.setDelimiterPrimary(delimiter);
        when(classRepository.findById(url)).thenReturn(Optional.of(characterClass));
    }

    private String requirementsFor(String... urls) {
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(new MulticlassResponse());
        MulticlassRequest request = new MulticlassRequest();
        request.setLevels(Arrays.stream(urls).map(url -> new MulticlassLevelEntry(url, null, 1)).toList());
        return service.getMulticlass(request).getRequirements();
    }

    @Test
    void getMulticlassMergesWeaponPropertyFiltersWithoutDuplicates() {
        CharacterClass mainClass = characterClass("main");
        mainClass.setWeaponProficiency(new WeaponProficiency(Set.of(WeaponCategory.SIMPLE_MELEE),
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE)), null));

        CharacterClass addedClass = characterClass("added");
        MulticlassProficiency multiclassProficiency = new MulticlassProficiency();
        multiclassProficiency.setWeapon(new WeaponProficiency(null,
                List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT)),
                null));
        addedClass.setMulticlassProficiency(multiclassProficiency);

        MulticlassRequest request = new MulticlassRequest();
        request.setUrl("main");
        request.setLevel(1);
        MulticlassDto addedClassRequest = new MulticlassDto();
        addedClassRequest.setUrl("added");
        addedClassRequest.setLevel(1);
        request.setClasses(List.of(addedClassRequest));

        when(classRepository.findById("main")).thenReturn(Optional.of(mainClass));
        when(classRepository.findById("added")).thenReturn(Optional.of(addedClass));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(new MulticlassResponse());

        service.getMulticlass(request);

        ArgumentCaptor<CharacterClass> captor = ArgumentCaptor.forClass(CharacterClass.class);
        verify(multiclassMapper).toMulticlassResponse(captor.capture());
        assertEquals(List.of(new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.FINESSE),
                        new WeaponPropertyFilter(WeaponGroup.MARTIAL, Property.LIGHT)),
                captor.getValue().getWeaponProficiency().getPropertyFilters());
        // Исходный класс не изменился: фильтры скопированы, а не разделены.
        assertEquals(1, mainClass.getWeaponProficiency().getPropertyFilters().size());
    }

    @Test
    void getMulticlassUsesMulticlassCasterTypeWhenAnyClassOrSubclassIsCaster() {
        CharacterClass fighter = characterClass("fighter");
        CharacterClass eldritchKnight = characterClass("eldritch-knight");
        eldritchKnight.setCasterType(CasterType.THIRD);

        CharacterClass rogue = characterClass("rogue");
        CharacterClass arcaneTrickster = characterClass("arcane-trickster");
        arcaneTrickster.setCasterType(CasterType.THIRD);

        MulticlassRequest request = new MulticlassRequest();
        request.setUrl("fighter");
        request.setSubclass("eldritch-knight");
        request.setLevel(3);
        MulticlassDto rogueRequest = new MulticlassDto();
        rogueRequest.setUrl("rogue");
        rogueRequest.setSubclass("arcane-trickster");
        rogueRequest.setLevel(3);
        request.setClasses(List.of(rogueRequest));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("fighter")).thenReturn(Optional.of(fighter));
        when(classRepository.findById("eldritch-knight")).thenReturn(Optional.of(eldritchKnight));
        when(classRepository.findById("rogue")).thenReturn(Optional.of(rogue));
        when(classRepository.findById("arcane-trickster")).thenReturn(Optional.of(arcaneTrickster));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        ArgumentCaptor<CharacterClass> captor = ArgumentCaptor.forClass(CharacterClass.class);
        verify(multiclassMapper).toMulticlassResponse(captor.capture());
        assertEquals(CasterType.MULTICLASS, captor.getValue().getCasterType());
        assertEquals(2, response.getSpellcastingLevel());
        assertEquals(
                List.of(CasterType.THIRD, CasterType.THIRD),
                response.getMulticlass().stream().map(MulticlassInfo::getCasterType).toList()
        );
    }

    @Test
    void getMulticlassKeepsPactMagicOutOfSpellcastingLevelAndMarksItsSegments() {
        // Чародей 3, Колдун 1: уровень заклинателя 3 — ячейки договора считаются отдельно по сегменту PACT
        CharacterClass sorcerer = characterClass("sorcerer");
        sorcerer.setCasterType(CasterType.FULL);

        CharacterClass warlock = characterClass("warlock");
        warlock.setCasterType(CasterType.PACT);

        MulticlassRequest request = new MulticlassRequest();
        request.setLevels(List.of(
                new MulticlassLevelEntry("sorcerer", null, 3),
                new MulticlassLevelEntry("warlock", null, 1)
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("sorcerer")).thenReturn(Optional.of(sorcerer));
        when(classRepository.findById("warlock")).thenReturn(Optional.of(warlock));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        assertEquals(4, response.getCharacterLevel());
        assertEquals(3, response.getSpellcastingLevel());
        assertEquals(
                List.of(CasterType.FULL, CasterType.PACT),
                response.getMulticlass().stream().map(MulticlassInfo::getCasterType).toList()
        );
    }

    @Test
    void getMulticlassDoesNotDuplicateSpellcastingFeatureFromAdditionalSubclass() {
        CharacterClass fighter = characterClass("fighter");
        CharacterClass eldritchKnight = characterClass("eldritch-knight");
        eldritchKnight.setCasterType(CasterType.THIRD);
        eldritchKnight.setFeatures(List.of(feature()));

        CharacterClass rogue = characterClass("rogue");
        CharacterClass arcaneTrickster = characterClass("arcane-trickster");
        arcaneTrickster.setCasterType(CasterType.THIRD);
        arcaneTrickster.setFeatures(List.of(feature()));

        MulticlassRequest request = new MulticlassRequest();
        request.setUrl("fighter");
        request.setSubclass("eldritch-knight");
        request.setLevel(3);
        MulticlassDto rogueRequest = new MulticlassDto();
        rogueRequest.setUrl("rogue");
        rogueRequest.setSubclass("arcane-trickster");
        rogueRequest.setLevel(3);
        request.setClasses(List.of(rogueRequest));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("fighter")).thenReturn(Optional.of(fighter));
        when(classRepository.findById("eldritch-knight")).thenReturn(Optional.of(eldritchKnight));
        when(classRepository.findById("rogue")).thenReturn(Optional.of(rogue));
        when(classRepository.findById("arcane-trickster")).thenReturn(Optional.of(arcaneTrickster));
        when(classFeatureMapper.toDto(any(ClassFeature.class), anyBoolean()))
                .thenAnswer(invocation -> new ClassFeatureDto(invocation.getArgument(0), invocation.getArgument(1)));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        long spellcastingFeatures = response.getFeatures()
                .stream()
                .filter(feature -> feature.getName().equals("Использование заклинаний"))
                .count();
        assertEquals(1, spellcastingFeatures);
    }

    @Test
    void getMulticlassWithLevelsFormatSupportsRepeatedClassEntries() {
        // Сценарий: Воин 3, Волшебник 2, Воин 4 (ещё 1 уровень воина)
        // Умения должны идти в порядке взятия уровней
        CharacterClass fighter = characterClass("fighter");
        ClassFeature fighterFeature1 = classFeature("Боевой стиль", 1);
        ClassFeature fighterFeature2 = classFeature("Всплеск действий", 2);
        ClassFeature fighterFeature3 = classFeature("Архетип воина", 3);
        ClassFeature fighterFeature4 = classFeature("Увеличение характеристик", 4);
        fighter.setFeatures(List.of(fighterFeature1, fighterFeature2, fighterFeature3, fighterFeature4));

        CharacterClass wizard = characterClass("wizard");
        wizard.setCasterType(CasterType.FULL);
        ClassFeature wizardFeature1 = classFeature("Использование заклинаний", 1);
        ClassFeature wizardFeature2 = classFeature("Магическое восстановление", 1);
        ClassFeature wizardFeature3 = classFeature("Магическая традиция", 2);
        wizard.setFeatures(List.of(wizardFeature1, wizardFeature2, wizardFeature3));

        MulticlassRequest request = new MulticlassRequest();
        // level = абсолютный уровень класса после этого сегмента
        request.setLevels(List.of(
                new MulticlassLevelEntry("fighter", null, 3),  // воин 1-3
                new MulticlassLevelEntry("wizard", null, 2),   // волшебник 1-2
                new MulticlassLevelEntry("fighter", null, 4)   // воин 4 (ещё 1 уровень)
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("fighter")).thenReturn(Optional.of(fighter));
        when(classRepository.findById("wizard")).thenReturn(Optional.of(wizard));
        when(classFeatureMapper.toDto(any(ClassFeature.class), anyBoolean()))
                .thenAnswer(invocation -> new ClassFeatureDto(invocation.getArgument(0), invocation.getArgument(1)));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        // Total character level should be 6
        assertEquals(6, response.getCharacterLevel());

        // Features should be ordered by character level:
        // Fighter features at char levels 1,2,3 (class levels 1,2,3)
        // Wizard features at char levels 4,4,5 (class levels 1,1,2)
        // Fighter feature at char level 6 (class level 4)
        List<ClassFeatureDto> features = response.getFeatures();
        assertEquals(7, features.size());

        // First 3 features are from fighter (levels 1-3)
        assertEquals("Боевой стиль", features.get(0).getName());
        assertEquals(1, features.get(0).getLevel());
        assertEquals("Всплеск действий", features.get(1).getName());
        assertEquals(2, features.get(1).getLevel());
        assertEquals("Архетип воина", features.get(2).getName());
        assertEquals(3, features.get(2).getLevel());

        // Next 3 features are from wizard (char levels 4-5)
        assertEquals("Использование заклинаний", features.get(3).getName());
        assertEquals(4, features.get(3).getLevel());
        assertEquals("Магическое восстановление", features.get(4).getName());
        assertEquals(4, features.get(4).getLevel());
        assertEquals("Магическая традиция", features.get(5).getName());
        assertEquals(5, features.get(5).getLevel());

        // Last feature is fighter level 4 at char level 6
        assertEquals("Увеличение характеристик", features.get(6).getName());
        assertEquals(6, features.get(6).getLevel());
    }

    @Test
    void getMulticlassWithLevelsFormatReturnsFeaturesForEachRepeatedClassSegment() {
        CharacterClass fighter = characterClass("fighter-phb");
        fighter.setFeatures(List.of(
                classFeature("fighter-1", 1),
                classFeature("fighter-2", 2),
                classFeature("fighter-3", 3),
                classFeature("fighter-4", 4),
                classFeature("fighter-5", 5),
                classFeature("fighter-6", 6)
        ));

        CharacterClass bard = characterClass("bard-phb");
        bard.setFeatures(List.of(
                classFeature("bard-1", 1),
                classFeature("bard-2", 2),
                classFeature("bard-3", 3)
        ));

        MulticlassRequest request = new MulticlassRequest();
        request.setLevels(List.of(
                new MulticlassLevelEntry("fighter-phb", "battle-master-phb", 3),
                new MulticlassLevelEntry("bard-phb", "bard-college-of-valor-phb", 3),
                new MulticlassLevelEntry("fighter-phb", "battle-master-phb", 6)
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("fighter-phb")).thenReturn(Optional.of(fighter));
        when(classRepository.findById("bard-phb")).thenReturn(Optional.of(bard));
        when(classRepository.findById("battle-master-phb")).thenReturn(Optional.of(characterClass("battle-master-phb")));
        when(classRepository.findById("bard-college-of-valor-phb"))
                .thenReturn(Optional.of(characterClass("bard-college-of-valor-phb")));
        when(classFeatureMapper.toDto(any(ClassFeature.class), anyBoolean()))
                .thenAnswer(invocation -> new ClassFeatureDto(invocation.getArgument(0), invocation.getArgument(1)));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        List<String> featureNames = response.getFeatures()
                .stream()
                .map(ClassFeatureDto::getName)
                .toList();
        assertEquals(List.of(
                "fighter-1",
                "fighter-2",
                "fighter-3",
                "bard-1",
                "bard-2",
                "bard-3",
                "fighter-4",
                "fighter-5",
                "fighter-6"
        ), featureNames);
        assertEquals(9, response.getCharacterLevel());
    }

    @Test
    void getMulticlassWithLevelsFormatCalculatesSpellcastingLevelCorrectly() {
        // Волшебник 3, Воин 2, Волшебник 5 = итого 5 уровней волшебника, уровень заклинателя = 5
        CharacterClass wizard = characterClass("wizard");
        wizard.setCasterType(CasterType.FULL);

        CharacterClass fighter = characterClass("fighter");

        MulticlassRequest request = new MulticlassRequest();
        // level = абсолютный уровень класса после этого сегмента
        request.setLevels(List.of(
                new MulticlassLevelEntry("wizard", null, 3),  // волшебник 1-3
                new MulticlassLevelEntry("fighter", null, 2), // воин 1-2
                new MulticlassLevelEntry("wizard", null, 5)   // волшебник 4-5
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("wizard")).thenReturn(Optional.of(wizard));
        when(classRepository.findById("fighter")).thenReturn(Optional.of(fighter));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        assertEquals(7, response.getCharacterLevel());
        assertEquals(5, response.getSpellcastingLevel());
        assertEquals(
                List.of(CasterType.FULL, CasterType.NONE, CasterType.FULL),
                response.getMulticlass().stream().map(MulticlassInfo::getCasterType).toList()
        );
    }

    @Test
    void getMulticlassWithLevelsFormatMergesProficiencyOnlyOnce() {
        // Воин 3, Волшебник 2, Воин 4 — владения волшебника должны добавиться только один раз
        CharacterClass fighter = characterClass("fighter");
        CharacterClass wizard = characterClass("wizard");
        MulticlassProficiency wizardMulticlass = new MulticlassProficiency();
        wizardMulticlass.setWeapon(new WeaponProficiency(Set.of(WeaponCategory.SIMPLE_MELEE), null));
        wizard.setMulticlassProficiency(wizardMulticlass);

        MulticlassRequest request = new MulticlassRequest();
        // level = абсолютный уровень класса после этого сегмента
        request.setLevels(List.of(
                new MulticlassLevelEntry("fighter", null, 3),  // воин 1-3
                new MulticlassLevelEntry("wizard", null, 2),   // волшебник 1-2
                new MulticlassLevelEntry("fighter", null, 4)   // воин 4 (ещё 1 уровень)
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("fighter")).thenReturn(Optional.of(fighter));
        when(classRepository.findById("wizard")).thenReturn(Optional.of(wizard));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        ArgumentCaptor<CharacterClass> captor = ArgumentCaptor.forClass(CharacterClass.class);
        verify(multiclassMapper).toMulticlassResponse(captor.capture());
        // Weapon proficiency should contain SIMPLE_MELEE from wizard multiclass proficiency
        assertTrue(captor.getValue().getWeaponProficiency().getCategory().contains(WeaponCategory.SIMPLE_MELEE));
    }

    @Test
    void getMulticlassWithLevelsFormatMergesTableColumnsForRepeatedClass() {
        // Fighter 3 → Wizard 2 → Fighter 4: Fighter's table columns must appear once, not twice
        CharacterClass fighter = characterClass("fighter");
        ClassTableColumn fighterCol = new ClassTableColumn();
        fighterCol.setName("Всплески действий");
        fighterCol.setResourceRecovery(ClassResourceRecovery.SHORT_REST);
        ClassTableItem item1 = new ClassTableItem(); item1.setLevel(2); item1.setValue("1");
        ClassTableItem item2 = new ClassTableItem(); item2.setLevel(3); item2.setValue("1");
        ClassTableItem item3 = new ClassTableItem(); item3.setLevel(4); item3.setValue("2");
        fighterCol.setScaling(new java.util.ArrayList<>(List.of(item1, item2, item3)));
        fighter.setTable(List.of(fighterCol));

        CharacterClass wizard = characterClass("wizard");
        wizard.setTable(List.of());

        MulticlassRequest request = new MulticlassRequest();
        request.setLevels(List.of(
                new MulticlassLevelEntry("fighter", null, 3),
                new MulticlassLevelEntry("wizard", null, 2),
                new MulticlassLevelEntry("fighter", null, 4)
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById("fighter")).thenReturn(Optional.of(fighter));
        when(classRepository.findById("wizard")).thenReturn(Optional.of(wizard));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);

        ArgumentCaptor<CharacterClass> captor = ArgumentCaptor.forClass(CharacterClass.class);
        verify(multiclassMapper).toMulticlassResponse(captor.capture());

        List<ClassTableColumn> table = captor.getValue().getTable();
        // There must be exactly one column named "Всплески действий"
        long count = table.stream().filter(c -> c.getName().equals("Всплески действий")).count();
        assertEquals(1, count, "Duplicate table columns found for repeated class");

        // That single column must contain all 3 scaling rows (levels 2,3 from first segment + level 4 from second)
        ClassTableColumn merged = table.stream()
                .filter(c -> c.getName().equals("Всплески действий"))
                .findFirst()
                .orElseThrow();
        assertEquals(3, merged.getScaling().size());
        assertEquals(ClassResourceRecovery.SHORT_REST, merged.getResourceRecovery());
    }

    @Test
    void getMulticlassDoesNotStackExtraAttackFromDifferentClasses() {
        // Варвар 5 / Воин 5: «Дополнительные атаки» разных классов не складываются — всё ещё 2 атаки
        CharacterClass barbarian = characterClass("barbarian-phb");
        barbarian.setFeatures(List.of(extraAttack("Дополнительная атака", 5, "Вы можете атаковать 2 раза.")));
        CharacterClass fighter = characterClass("fighter-phb");
        fighter.setFeatures(List.of(
                extraAttack("Дополнительная атака", 5, "Вы можете атаковать 2 раза."),
                extraAttack("Две дополнительные атаки", 11, "Вы можете атаковать 3 раза.")
        ));

        MulticlassResponse response = multiclass(barbarian, 5, fighter, 5);

        List<ClassFeatureDto> features = response.getFeatures();
        assertEquals(List.of("Дополнительная атака", "Дополнительная атака"),
                features.stream().map(ClassFeatureDto::getName).toList());
        assertEquals("[\"Вы можете атаковать 2 раза.\"]", features.get(0).getDescription());
        String repeated = features.get(1).getDescription();
        assertTrue(repeated.startsWith("[\"Вы можете атаковать 2 раза.\",\"{@b Мультикласс.}"), repeated);
        assertFalse(repeated.contains("3 раза"), repeated);
    }

    @Test
    void getMulticlassKeepsFighterOwnExtraAttackProgression() {
        // Воин 11 / Паладин 5: у Воина свои «Две дополнительные атаки» (3 атаки), паладинская не добавляет ещё одну
        CharacterClass fighter = characterClass("fighter-phb");
        fighter.setFeatures(List.of(
                extraAttack("Дополнительная атака", 5, "Вы можете атаковать 2 раза."),
                extraAttack("Две дополнительные атаки", 11, "Вы можете атаковать 3 раза.")
        ));
        CharacterClass paladin = characterClass("paladin-phb");
        paladin.setFeatures(List.of(extraAttack("Дополнительная атака", 5, "Вы можете атаковать 2 раза.")));

        MulticlassResponse response = multiclass(fighter, 11, paladin, 5);

        List<ClassFeatureDto> features = response.getFeatures();
        assertEquals(List.of("Дополнительная атака", "Две дополнительные атаки", "Дополнительная атака"),
                features.stream().map(ClassFeatureDto::getName).toList());
        assertEquals("[\"Вы можете атаковать 2 раза.\"]", features.get(0).getDescription());
        assertEquals("[\"Вы можете атаковать 3 раза.\"]", features.get(1).getDescription());
        assertTrue(features.get(2).getDescription().contains("{@b Мультикласс.}"));
    }

    private MulticlassResponse multiclass(CharacterClass main, int mainLevel, CharacterClass added, int addedLevel) {
        MulticlassRequest request = new MulticlassRequest();
        request.setLevels(List.of(
                new MulticlassLevelEntry(main.getUrl(), null, mainLevel),
                new MulticlassLevelEntry(added.getUrl(), null, addedLevel)
        ));

        MulticlassResponse response = new MulticlassResponse();
        when(classRepository.findById(main.getUrl())).thenReturn(Optional.of(main));
        when(classRepository.findById(added.getUrl())).thenReturn(Optional.of(added));
        when(classFeatureMapper.toDto(any(ClassFeature.class), anyBoolean()))
                .thenAnswer(invocation -> new ClassFeatureDto(invocation.getArgument(0), invocation.getArgument(1)));
        when(multiclassMapper.toMulticlassResponse(any(CharacterClass.class))).thenReturn(response);

        service.getMulticlass(request);
        return response;
    }

    private ClassFeature extraAttack(String name, int level, String text) {
        ClassFeature classFeature = classFeature(name, level);
        classFeature.setDescription("[\"" + text + "\"]");
        return classFeature;
    }

    private CharacterClass characterClass(String url) {
        CharacterClass characterClass = new CharacterClass();
        characterClass.setUrl(url);
        characterClass.setName(url);
        characterClass.setHitDice(Dice.d8);
        characterClass.setCasterType(CasterType.NONE);
        characterClass.setPrimaryCharacteristics(Set.of(Ability.STRENGTH));
        characterClass.setSavingThrows(Set.of(Ability.STRENGTH));
        characterClass.setFeatures(List.of());
        characterClass.setTable(List.of());
        return characterClass;
    }

    private ClassFeature feature() {
        ClassFeature classFeature = new ClassFeature();
        classFeature.setName("Использование заклинаний");
        classFeature.setLevel(3);
        classFeature.setScaling(List.of());
        classFeature.setOptions(List.of());
        return classFeature;
    }

    private ClassFeature classFeature(String name, int level) {
        ClassFeature classFeature = new ClassFeature();
        classFeature.setName(name);
        classFeature.setLevel(level);
        classFeature.setScaling(List.of());
        classFeature.setOptions(List.of());
        return classFeature;
    }
}
