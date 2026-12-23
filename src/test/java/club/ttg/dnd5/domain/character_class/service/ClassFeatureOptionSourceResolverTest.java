package club.ttg.dnd5.domain.character_class.service;

import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.model.ClassFeature;
import club.ttg.dnd5.domain.character_class.model.ClassFeatureOption;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureDto;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureOptionDto;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureOptionRequest;
import club.ttg.dnd5.domain.character_class.rest.mapper.ClassMapper;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.model.SourceOfficiality;
import club.ttg.dnd5.domain.source.repository.SourceRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ClassFeatureOptionSourceResolverTest {
    private final SourceRepository sourceRepository = mock(SourceRepository.class);
    private final ClassFeatureOptionSourceResolver resolver = new ClassFeatureOptionSourceResolver(sourceRepository);
    private final ClassMapper classMapper = mock(ClassMapper.class, Mockito.CALLS_REAL_METHODS);

    @Test
    void ownSourceWinsOverClassSource() {
        when(sourceRepository.findAllByUrlIn(Set.of("wow"))).thenReturn(List.of(source("wow", "WOW")));
        List<ClassFeatureDto> features = classMapper.toFeaturesDto(
                characterClass("PHB", option(null), option("wow")));

        resolver.resolve(features);

        assertEquals(List.of("PHB", "WOW"), labels(features));
        assertEquals("3rd", features.getFirst().getOptions().getLast().getSource().getGroup().getLabel());
    }

    /** На странице подкласса варианты класса остаются в источнике класса, а не подкласса. */
    @Test
    void inheritedFeatureKeepsParentSource() {
        CharacterClass subclass = characterClass("WOW", option(null));
        subclass.setParent(characterClass("PHB", option(null)));

        List<ClassFeatureDto> features = classMapper.toFeaturesDto(subclass);
        resolver.resolve(features);

        assertEquals(List.of("PHB", "WOW"), labels(features));
        verifyNoInteractions(sourceRepository);
    }

    @Test
    void unknownSourceIsNotReplacedWithClassSource() {
        when(sourceRepository.findAllByUrlIn(Set.of("gone"))).thenReturn(List.of());
        List<ClassFeatureDto> features = classMapper.toFeaturesDto(characterClass("PHB", option("gone")));

        resolver.resolve(features);

        assertNull(features.getFirst().getOptions().getFirst().getSource());
    }

    @Test
    void sourceUrlIsStoredFromRequestAndSurvivesCopy() {
        ClassFeatureOptionRequest request = new ClassFeatureOptionRequest();
        request.setSourceUrl("wow");
        assertEquals("wow", new ClassFeatureOption(new ClassFeatureOption(request)).getSourceUrl());

        request.setSourceUrl(" ");
        assertNull(new ClassFeatureOption(request).getSourceUrl());
    }

    private static List<String> labels(List<ClassFeatureDto> features) {
        return features.stream()
                .flatMap(feature -> feature.getOptions().stream())
                .map(ClassFeatureOptionDto::getSource)
                .map(source -> source.getName().getLabel())
                .toList();
    }

    private static CharacterClass characterClass(String acronym, ClassFeatureOption... options) {
        ClassFeature feature = new ClassFeature();
        feature.setLevel(1);
        feature.setOptions(List.of(options));
        CharacterClass characterClass = new CharacterClass();
        characterClass.setSource(source(acronym.toLowerCase(), acronym));
        characterClass.setFeatures(List.of(feature));
        return characterClass;
    }

    private static ClassFeatureOption option(String sourceUrl) {
        ClassFeatureOption option = new ClassFeatureOption();
        option.setSourceUrl(sourceUrl);
        return option;
    }

    private static Source source(String url, String acronym) {
        Source source = new Source();
        source.setUrl(url);
        source.setAcronym(acronym);
        source.setName(acronym);
        source.setOfficiality(SourceOfficiality.THIRD_PARTY);
        return source;
    }
}
