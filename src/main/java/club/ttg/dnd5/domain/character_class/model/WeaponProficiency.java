package club.ttg.dnd5.domain.character_class.model;

import club.ttg.dnd5.domain.common.dictionary.WeaponCategory;
import club.ttg.dnd5.domain.common.dictionary.WeaponGroup;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class WeaponProficiency {
    private Set<WeaponCategory> category;
    /**
     * Владение оружием по свойству («воинское оружие со свойством Фехтовальное или
     * Лёгкое»). Несколько фильтров объединяются через ИЛИ. {@code null} или пусто —
     * владения по свойству нет.
     */
    private List<WeaponPropertyFilter> propertyFilters;
    private String custom;

    public WeaponProficiency(Set<WeaponCategory> category, String custom) {
        this(category, null, custom);
    }

    /** Нет ни категорий, ни фильтров по свойству. */
    public boolean hasNoStructuredData() {
        return (category == null || category.isEmpty())
                && (propertyFilters == null || propertyFilters.isEmpty());
    }

    /**
     * Фильтры по свойству человеческим текстом: фильтры одной группы склеиваются через
     * «или» — «воинское оружие со свойством Фехтовальное или Лёгкое». Группы разделены
     * запятой. Пустая строка, если фильтров нет.
     */
    public String propertyFiltersText() {
        if (propertyFilters == null || propertyFilters.isEmpty()) {
            return "";
        }
        Map<WeaponGroup, List<String>> byGroup = new LinkedHashMap<>();
        propertyFilters.stream()
                .filter(Objects::nonNull)
                .filter(filter -> filter.group() != null && filter.property() != null)
                .forEach(filter -> {
                    List<String> names = byGroup.computeIfAbsent(filter.group(), group -> new ArrayList<>());
                    String name = filter.property().getName();
                    if (!names.contains(name)) {
                        names.add(name);
                    }
                });
        return byGroup.entrySet().stream()
                .map(entry -> entry.getKey().getName().toLowerCase(Locale.ROOT) + " оружие со свойством "
                        + String.join(" или ", entry.getValue()))
                .collect(Collectors.joining(", "));
    }

    @Override
    public String toString() {
        String categories = category == null ? "" : category.stream()
                .filter(Objects::nonNull)
                .map(WeaponCategory::getName)
                .collect(Collectors.joining(", "));
        return Stream.of(categories, propertyFiltersText(), custom)
                .filter(StringUtils::hasText)
                .collect(Collectors.joining(", "));
    }
}
