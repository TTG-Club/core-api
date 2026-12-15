package club.ttg.dnd5.domain.common.version;

import club.ttg.dnd5.domain.common.model.NamedEntity;
import lombok.RequiredArgsConstructor;
import org.mapstruct.AfterMapping;
import org.mapstruct.MappingTarget;
import org.springframework.stereotype.Component;

/**
 * Проверка основы записи ({@code baseUrl}) сразу после переноса полей формы в сущность.
 *
 * <p>Подключается в {@code uses} маппера раздела: MapStruct вызывает её после каждого
 * метода, который собирает или обновляет запись каталога, — при создании, правке, смене
 * адреса и в предпросмотре. Так проверку не забыть ни на одном из этих путей.</p>
 */
@Component
@RequiredArgsConstructor
public class EntityBaseUrlMapping {
    private final EntityVersionService versionService;

    @AfterMapping
    public void resolveBaseUrl(@MappingTarget NamedEntity entity) {
        versionService.resolveBaseUrl(entity);
    }
}
