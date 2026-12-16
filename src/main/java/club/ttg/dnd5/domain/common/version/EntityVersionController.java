package club.ttg.dnd5.domain.common.version;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v2/versions")
@Tag(name = "Версии записей", description = "Версии записи каталога из разных источников")
public class EntityVersionController {
    private final EntityVersionService versionService;

    @Operation(summary = "Версии записи",
            description = "Основа и записи, сделанные на её основе, для переключателя в шапке. Пусто, если "
                    + "видимая версия одна. Раздел — первый сегмент пути API: classes, spells, magic-items...")
    @GetMapping("/{section}/{url}")
    public List<EntityVersionResponse> getVersions(@PathVariable String section, @PathVariable String url) {
        return versionService.findVersions(section, url);
    }
}
