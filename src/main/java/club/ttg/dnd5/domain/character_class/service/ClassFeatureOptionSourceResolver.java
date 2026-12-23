package club.ttg.dnd5.domain.character_class.service;

import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureDto;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureOptionDto;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.repository.SourceRepository;
import club.ttg.dnd5.domain.source.rest.mapper.SourceResponseFactory;
import club.ttg.dnd5.domain.source.service.SourceSavedFilterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Подставляет вариантам умений их собственный источник — одним запросом на весь класс.
 *
 * <p>Источник класса варианты без собственного получают раньше, при сборке умений
 * ({@link ClassFeatureDto#withOwnerSource}). Ненайденный адрес оставляет вариант без
 * источника: приписать его книге класса было бы неправдой.</p>
 */
@Component
@RequiredArgsConstructor
public class ClassFeatureOptionSourceResolver {
    private final SourceRepository sourceRepository;
    private final SourceSavedFilterService sourceSavedFilterService;

    public void resolve(List<ClassFeatureDto> features) {
        List<ClassFeatureOptionDto> options = otherSourceOptions(features);

        if (options.isEmpty()) {
            return;
        }

        Map<String, Source> sourcesByUrl = sourceRepository.findAllByUrlIn(options.stream()
                        .map(ClassFeatureOptionDto::getSourceUrl)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(Source::getUrl, Function.identity()));

        options.forEach(option -> option.setSource(Optional.ofNullable(sourcesByUrl.get(option.getSourceUrl()))
                .map(SourceResponseFactory::of)
                .orElse(null)));
    }

    /**
     * То же для показа пользователю: варианты из книг, выключенных у него в профиле,
     * помечаются ({@link ClassFeatureOptionDto#isSourceDisabled()}).
     *
     * <p>Варианты из источника самого класса не помечаются: класс уже открыт, и без
     * собственных вариантов его умение осталось бы пустым.</p>
     */
    public void resolveForUser(List<ClassFeatureDto> features) {
        resolve(features);

        List<ClassFeatureOptionDto> options = otherSourceOptions(features).stream()
                .filter(option -> option.getSource() != null)
                .toList();

        if (options.isEmpty()) {
            return;
        }

        Set<String> enabledSources = sourceSavedFilterService.getSavedSources();
        options.forEach(option -> option.setSourceDisabled(
                !enabledSources.contains(option.getSource().getName().getLabel())));
    }

    private static List<ClassFeatureOptionDto> otherSourceOptions(List<ClassFeatureDto> features) {
        return Optional.ofNullable(features).orElse(List.of())
                .stream()
                .map(ClassFeatureDto::getOptions)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(ClassFeatureOptionDto::isOtherSource)
                .toList();
    }
}
