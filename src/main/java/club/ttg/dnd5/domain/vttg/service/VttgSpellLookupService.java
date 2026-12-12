package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.spell.model.Spell;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Заклинания по ссылкам в форме VTTG — для листа персонажа, который забирает модуль импорта VTTG
 * ({@link VttgCharacterSheetService}).
 *
 * <p>Лист персонажа знает свои заклинания только ссылками, а модуль импорта в VTTG должен
 * положить их на лист целиком, не заглядывая в компендиум мира. Поэтому ответ с листом
 * несёт именно заклинания листа, а форма записи — та же, что у
 * компендиума: тот же {@link VttgSpellMapper}, иначе заклинание на импортированном листе
 * разошлось бы с тем же заклинанием из компендиума.</p>
 *
 * <p>Правило подписки то же, что у выгрузки компендиума: без действующей подписки у
 * заклинаний вне SRD вырезаются активные эффекты ({@link VttgAutomationStripper}).</p>
 */
@Service
@RequiredArgsConstructor
public class VttgSpellLookupService {
    /**
     * Предел ссылок за запрос. Самая толстая книга заклинаний — несколько десятков записей;
     * предел лишь не даёт выкачать весь справочник одним запросом.
     */
    static final int MAX_URLS = 200;

    private final SpellRepository spellRepository;
    private final VttgSpellMapper spellMapper;
    private final VttgAutomationStripper automationStripper;

    /**
     * @param urls       ссылки заклинаний; повторы и пустые отбрасываются
     * @param automation объём автоматизации пользователя
     * @return заклинания в порядке запроса; скрытых и несуществующих среди них нет
     */
    @Transactional(readOnly = true)
    public List<Object> findByUrls(Collection<String> urls, VttgAutomation automation) {
        Set<String> requested = urls == null
                ? Set.of()
                : urls.stream()
                        .filter(StringUtils::hasText)
                        .map(String::trim)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
        if (requested.size() > MAX_URLS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Слишком много заклинаний за один запрос: не больше " + MAX_URLS);
        }
        if (requested.isEmpty()) {
            return List.of();
        }

        Map<String, Spell> found = spellRepository.findAllForVttgExportByUrls(requested).stream()
                .filter(spell -> !spell.isHiddenEntity())
                .collect(Collectors.toMap(Spell::getUrl, Function.identity(), (first, second) -> first));

        return requested.stream()
                .map(found::get)
                .filter(Objects::nonNull)
                .map(spell -> {
                    Object payload = spellMapper.toVttg(spell);
                    return automation == VttgAutomation.FULL ? payload : automationStripper.strip(payload);
                })
                .toList();
    }
}
