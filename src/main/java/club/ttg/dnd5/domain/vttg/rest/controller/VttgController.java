package club.ttg.dnd5.domain.vttg.rest.controller;

import club.ttg.dnd5.domain.vttg.rest.dto.VttgChangesResponse;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgChangesStatus;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgInventoryItem;
import club.ttg.dnd5.domain.vttg.service.VttgAccessService;
import club.ttg.dnd5.domain.vttg.service.VttgAutomation;
import club.ttg.dnd5.domain.vttg.service.VttgChangesService;
import club.ttg.dnd5.domain.vttg.service.VttgDownloadService;
import club.ttg.dnd5.domain.vttg.service.VttgItemLookupService;
import club.ttg.dnd5.domain.vttg.service.VttgSpellLookupService;
import club.ttg.dnd5.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.annotation.Secured;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@Tag(name = "VTTG", description = "Экспорт контента TTG Club в модули VTTG")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v2/vttg")
@Secured({"USER", "VTTG", "ADMIN"})
public class VttgController {
    private final VttgAccessService accessService;
    private final VttgChangesService changesService;
    private final VttgDownloadService downloadService;
    private final VttgSpellLookupService spellLookupService;
    private final VttgItemLookupService itemLookupService;

    @Operation(summary = "Проверить наличие изменений для VTTG (лёгкий индикатор)",
            description = "Возвращает число добавленных/изменённых/скрытых сущностей в окне (since, now]. "
                    + "Без полезной нагрузки — для отображения индикатора «есть обновления».")
    @GetMapping("/changes/status")
    public VttgChangesStatus getChangesStatus(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
            @RequestParam(required = false) String srdVersion,
            @RequestParam(required = false) Set<String> types) {
        return changesService.status(since, srdVersion, types, accessService.access().automation());
    }

    @Operation(summary = "Получить дельту изменений сущностей для VTTG",
            description = "Добавленные/изменённые видимые сущности (upserts) в окне (since, now]. "
                    + "Скрытые сущности (мягкое удаление на стороне источника) не возвращаются. "
                    + "После успешного применения клиент сохраняет until как новый курсор since. "
                    + "Для первичной загрузки используйте /module или since по умолчанию (с начала времён).")
    @GetMapping("/changes")
    public VttgChangesResponse getChanges(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant since,
            @RequestParam(required = false) String srdVersion,
            @RequestParam(required = false) Set<String> types) {
        VttgAutomation automation = accessService.access().automation();
        // До вызова сервиса: полная выгрузка кэшируется, а скачивание из кэша тоже считается.
        downloadService.record(SecurityUtils.getUser().getUsername(), since, automation);
        return changesService.changes(since, srdVersion, types, automation);
    }

    @Operation(summary = "Заклинания по ссылкам в форме VTTG",
            description = "Для экспорта листа персонажа: заклинания листа целиком, в той же форме, что у "
                    + "компендиума VTTG, в порядке запроса. Скрытые и несуществующие пропускаются. "
                    + "Без действующей подписки у заклинаний вне SRD вырезаны активные эффекты. "
                    + "Скачиванием компендиума не считается.")
    @GetMapping("/spells")
    public List<Object> getSpells(@RequestParam(name = "url", required = false) List<String> urls) {
        return spellLookupService.findByUrls(urls, accessService.access().automation());
    }

    @Operation(summary = "Предметы и магические предметы по ссылкам в форме VTTG",
            description = "Для экспорта листа персонажа: предметы листа целиком, в той же форме, что у "
                    + "компендиума VTTG. Ссылки обычных предметов — в item, магических — в magicItem; "
                    + "ответ — сначала обычные, потом магические, в порядке запроса. Скрытые и "
                    + "несуществующие пропускаются. Без действующей подписки у записей вне SRD "
                    + "вырезаны активные эффекты. Скачиванием компендиума не считается.")
    @GetMapping("/items")
    public List<VttgInventoryItem> getItems(
            @RequestParam(name = "item", required = false) List<String> itemUrls,
            @RequestParam(name = "magicItem", required = false) List<String> magicItemUrls) {
        return itemLookupService.findByUrls(itemUrls, magicItemUrls, accessService.access().automation());
    }
}
