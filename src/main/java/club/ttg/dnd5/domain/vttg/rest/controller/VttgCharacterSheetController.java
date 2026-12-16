package club.ttg.dnd5.domain.vttg.rest.controller;

import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheet;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateRequest;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetStateResponse;
import club.ttg.dnd5.domain.vttg.rest.dto.VttgCharacterSheetSummary;
import club.ttg.dnd5.domain.vttg.service.VttgAccessService;
import club.ttg.dnd5.domain.vttg.service.VttgCharacterSheetService;
import club.ttg.dnd5.domain.vttg.service.VttgCharacterSheetStateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.annotation.Secured;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Листы персонажа для модуля импорта в VTTG.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "VTTG", description = "Экспорт контента TTG Club в модули VTTG")
@RequestMapping("/api/v2/vttg/character-sheets")
@Secured({"USER", "VTTG", "ADMIN"})
public class VttgCharacterSheetController {
    private final VttgAccessService accessService;
    private final VttgCharacterSheetService characterSheetService;
    private final VttgCharacterSheetStateService characterSheetStateService;

    @Operation(summary = "Листы персонажа для выбора в VTTG",
            description = "Свои активные листы, затем чужие, сохранённые по живой ссылке «поделиться» "
                    + "(в том числе с правом редактирования): название, уровень, вид, классы, портрет, "
                    + "версия и дата сохранения и вид доступа (owner / editor / shared) — без документа листа.")
    @GetMapping
    public List<VttgCharacterSheetSummary> findMine() {
        return characterSheetService.findMine();
    }

    @Operation(summary = "Лист персонажа для импорта в VTTG",
            description = "Документ листа и каталожные заклинания и предметы в форме компендиума VTTG. "
                    + "Доступен владельцу, редактору и тому, кто сохранил лист по живой ссылке «поделиться». "
                    + "Без действующей подписки у контента вне SRD "
                    + "вырезаны механика и активные эффекты — и в записях, и в документе листа.")
    @GetMapping("/{id}")
    public VttgCharacterSheet findById(@PathVariable final UUID id) {
        return characterSheetService.findById(id, accessService.access().automation());
    }

    @Operation(summary = "Состояние персонажа из VTTG на лист",
            description = "Пишет на лист хиты, опыт, вдохновение, монеты, потраченные ячейки, кости хитов "
                    + "и заряды ресурсов — только присланные поля; состав персонажа и остальной документ не "
                    + "меняются. Владельцу и редактору — все поля, сохранившему лист по ссылке — только хиты "
                    + "(иначе 403). Устаревшая version — 409.")
    @PatchMapping("/{id}/state")
    public VttgCharacterSheetStateResponse updateState(@PathVariable final UUID id,
            @RequestBody @Valid final VttgCharacterSheetStateRequest request) {
        return characterSheetStateService.updateState(id, request);
    }
}
