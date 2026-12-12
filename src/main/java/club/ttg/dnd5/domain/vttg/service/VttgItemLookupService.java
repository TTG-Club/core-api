package club.ttg.dnd5.domain.vttg.service;

import club.ttg.dnd5.domain.common.model.NamedEntity;
import club.ttg.dnd5.domain.item.model.Item;
import club.ttg.dnd5.domain.item.repository.ItemRepository;
import club.ttg.dnd5.domain.magic.model.MagicItem;
import club.ttg.dnd5.domain.magic.repository.MagicItemRepository;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgInventoryItem;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Предметы и магические предметы по ссылкам в форме VTTG — для листа персонажа, который забирает
 * модуль импорта VTTG ({@link VttgCharacterSheetService}).
 *
 * <p>Лист знает свои предметы только ссылками, а модуль импорта в VTTG должен положить их в
 * снаряжение целиком, не заглядывая в компендиум мира. Форма записи — та же, что у компендиума
 * ({@link VttgItemMapper}, {@link VttgMagicItemMapper}).</p>
 *
 * <p>Два отличия от выгрузки компендиума. Обычный предмет отдаётся, даже если в компендиум он
 * не идёт отдельной записью (пачка стрел): на листе он есть, и терять его нельзя. Магический
 * предмет отдаётся одной записью, без раскрытия по базам («полулаты или латы»), — на листе он
 * тоже один. Магические предметы без конкретной записи (редкость «варьируется», «+1, +2 или
 * +3») не отдаются, как и в компендиуме.</p>
 *
 * <p>Правило подписки то же, что у компендиума: без действующей подписки у записей вне SRD
 * вырезаются активные эффекты ({@link VttgAutomationStripper}).</p>
 */
@Service
@RequiredArgsConstructor
public class VttgItemLookupService {
    /** Предел ссылок за запрос (обычных и магических вместе). */
    static final int MAX_URLS = 300;

    private final ItemRepository itemRepository;
    private final MagicItemRepository magicItemRepository;
    private final VttgItemMapper itemMapper;
    private final VttgMagicItemMapper magicItemMapper;
    private final VttgAutomationStripper automationStripper;
    private final ObjectMapper objectMapper;

    /**
     * @param itemUrls      ссылки обычных предметов; повторы и пустые отбрасываются
     * @param magicItemUrls ссылки магических предметов; повторы и пустые отбрасываются
     * @param automation    объём автоматизации пользователя
     * @return сначала обычные, потом магические — каждые в порядке запроса; скрытых и
     *         несуществующих среди них нет
     */
    @Transactional(readOnly = true)
    public List<VttgInventoryItem> findByUrls(Collection<String> itemUrls,
                                              Collection<String> magicItemUrls,
                                              VttgAutomation automation) {
        Set<String> items = normalize(itemUrls);
        Set<String> magicItems = normalize(magicItemUrls);
        if (items.size() + magicItems.size() > MAX_URLS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Слишком много предметов за один запрос: не больше " + MAX_URLS);
        }

        Map<String, Item> foundItems = items.isEmpty()
                ? Map.of()
                : visibleByUrl(itemRepository.findAllForVttgExportByUrls(items));
        Map<String, MagicItem> foundMagicItems = magicItems.isEmpty()
                ? Map.of()
                : visibleByUrl(magicItemRepository.findAllForVttgExportByUrls(magicItems));
        // Зачарования «+1/+2/+3» делят базу: кэш убирает повторные поиски базы в пределах ответа.
        Map<String, List<Item>> baseCache = new HashMap<>();

        return Stream.concat(
                items.stream()
                        .map(url -> entry(VttgInventoryItem.ITEM_ORIGIN, url, foundItems.get(url),
                                itemMapper::toVttg, automation)),
                magicItems.stream()
                        .map(url -> entry(VttgInventoryItem.MAGIC_ITEM_ORIGIN, url, foundMagicItems.get(url),
                                item -> magicItemMapper.toVttg(item, baseCache), automation)))
                .filter(Objects::nonNull)
                .toList();
    }

    private <T> VttgInventoryItem entry(String origin, String url, T entity, Function<T, Object> mapper,
                                        VttgAutomation automation) {
        if (entity == null) {
            return null;
        }
        Object payload = mapper.apply(entity);
        if (automation == VttgAutomation.FULL) {
            return new VttgInventoryItem(origin, url, payload);
        }
        // Обычный предмет маппится в Map, а стриппер карты не трогает (так он пропускает
        // разделители черт) — поэтому запись сначала становится деревом JSON, как в /changes.
        return new VttgInventoryItem(origin, url, automationStripper.strip(objectMapper.valueToTree(payload)));
    }

    private static Set<String> normalize(Collection<String> urls) {
        return urls == null
                ? Set.of()
                : urls.stream()
                        .filter(StringUtils::hasText)
                        .map(String::trim)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static <T extends NamedEntity> Map<String, T> visibleByUrl(List<T> entities) {
        return entities.stream()
                .filter(entity -> !entity.isHiddenEntity())
                .collect(Collectors.toMap(NamedEntity::getUrl, Function.identity(), (first, second) -> first));
    }
}
