package club.ttg.dnd5.domain.common.version;

import club.ttg.dnd5.domain.common.model.NamedEntity;
import club.ttg.dnd5.domain.common.rest.dto.NameResponse;
import club.ttg.dnd5.domain.common.url.CatalogTables;
import club.ttg.dnd5.domain.source.model.SourceOfficiality;
import club.ttg.dnd5.dto.base.SourceResponse;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Версии записей каталога: запись-основа и записи, сделанные на её основе
 * ({@link NamedEntity#getBaseUrl()}).
 *
 * <p>Работает с таблицами разделов напрямую: связь у всех разделов одна и та же
 * колонка {@code base_url}, а у сущностей разных разделов нет общего репозитория.
 * Имена таблиц берутся только из {@link CatalogTables}, поэтому подставляются в запрос
 * строкой.</p>
 */
@Service
@RequiredArgsConstructor
public class EntityVersionService {
    private final JdbcTemplate jdbc;

    /**
     * Проверяет основу записи и приводит её к корню группы версий.
     *
     * <p>Цепочек не бывает: если выбранная основа сама чья-то версия, запись становится
     * версией её основы. Запись, у которой уже есть свои версии, сама основа и версией
     * другой стать не может, — иначе её версии оказались бы на два шага от корня.</p>
     *
     * @param entity запись после переноса полей из формы; {@code url} — её текущий адрес
     *               в базе (при правке) или новый (при создании)
     */
    public void resolveBaseUrl(NamedEntity entity) {
        String baseUrl = entity.getBaseUrl();
        if (baseUrl == null) {
            return;
        }
        String table = catalogTable(entity);
        String url = entity.getUrl();
        if (baseUrl.equals(url)) {
            throw badRequest("Запись не может быть версией самой себя");
        }
        BaseRow base = findBase(table, baseUrl)
                .filter(row -> !row.hidden())
                .orElseThrow(() -> badRequest(String.format("Запись-основа %s не найдена в этом разделе", baseUrl)));
        String root = base.baseUrl() == null ? baseUrl : base.baseUrl();
        if (root.equals(url)) {
            throw badRequest(String.format("Запись %s — версия этой записи и не может быть её основой", baseUrl));
        }
        if (StringUtils.hasText(url) && hasVersions(table, url)) {
            throw badRequest(String.format(
                    "У записи %s есть свои версии: она сама основа и не может быть версией другой", url));
        }
        entity.setBaseUrl(root);
    }

    /**
     * Переносит версии на новый адрес записи, когда смена адреса в форме пересоздала её
     * (удаление и вставка). Внешний ключ {@code base_url} проверяется в конце транзакции,
     * поэтому переносить можно и после вставки новой записи.
     *
     * @param renamed запись под новым адресом
     * @param oldUrl  прежний адрес
     */
    public void moveVersions(NamedEntity renamed, String oldUrl) {
        String table = catalogTable(renamed);
        int moved = jdbc.update(
                "update " + quote(table) + " set base_url = ? where base_url = ?", renamed.getUrl(), oldUrl);
        if (moved > 0 && renamed.getBaseUrl() != null) {
            throw badRequest(String.format(
                    "У записи %s есть свои версии: она сама основа и не может быть версией другой", oldUrl));
        }
    }

    /**
     * Версии записи для переключателя: основа первой, остальные по источнику. Скрытые
     * записи не показываются, но связь через скрытую основу сохраняется.
     *
     * @param section раздел ({@code classes}, {@code spells}, ...)
     * @param url     адрес любой версии
     * @return версии; пусто, если видимая версия одна или записи нет
     */
    public List<EntityVersionResponse> findVersions(String section, String url) {
        String table = CatalogTables.table(section)
                .orElseThrow(() -> new EntityNotFoundException("Раздел не найден: " + section));
        String sql = """
                with root as (select coalesce(base_url, url) as url from %1$s where url = ?)
                select entity.url, entity.name, entity.english, entity.url = root.url as is_base,
                       source.name as source_name, source.english as source_english,
                       source.acronym as source_acronym, source.officiality as source_officiality
                from %1$s entity
                         join root on entity.url = root.url or entity.base_url = root.url
                         left join source on source.acronym = entity.source
                where not entity.is_hidden_entity
                order by is_base desc, source.acronym nulls last, entity.url
                """.formatted(quote(table));
        List<EntityVersionResponse> versions = jdbc.query(sql, EntityVersionService::toVersion, url);
        return versions.size() > 1 ? versions : List.of();
    }

    private boolean hasVersions(String table, String url) {
        Boolean exists = jdbc.queryForObject(
                "select exists(select 1 from " + quote(table) + " where base_url = ?)", Boolean.class, url);
        return Boolean.TRUE.equals(exists);
    }

    private Optional<BaseRow> findBase(String table, String url) {
        return jdbc.query("select base_url, is_hidden_entity from " + quote(table) + " where url = ?",
                        (resultSet, row) -> new BaseRow(resultSet.getString("base_url"),
                                resultSet.getBoolean("is_hidden_entity")),
                        url)
                .stream()
                .findFirst();
    }

    private static EntityVersionResponse toVersion(ResultSet resultSet, int row) throws SQLException {
        NameResponse name = NameResponse.builder()
                .name(resultSet.getString("name"))
                .english(resultSet.getString("english"))
                .build();
        return new EntityVersionResponse(resultSet.getString("url"), name, toSource(resultSet),
                resultSet.getBoolean("is_base"));
    }

    private static SourceResponse toSource(ResultSet resultSet) throws SQLException {
        String acronym = resultSet.getString("source_acronym");
        if (acronym == null) {
            return null;
        }
        NameResponse sourceName = NameResponse.builder()
                .name(resultSet.getString("source_name"))
                .english(resultSet.getString("source_english"))
                .label(acronym)
                .build();
        NameResponse group = Optional.ofNullable(resultSet.getString("source_officiality"))
                .map(SourceOfficiality::valueOf)
                .map(officiality -> NameResponse.builder()
                        .name(officiality.getGroup())
                        .label(officiality.getLabel())
                        .build())
                .orElseGet(NameResponse::new);
        return SourceResponse.builder().name(sourceName).group(group).build();
    }

    private static String catalogTable(NamedEntity entity) {
        return CatalogTables.tableOf(entity.getClass())
                .filter(table -> CatalogTables.section(table).isPresent())
                .orElseThrow(() -> new IllegalStateException(
                        "Версии есть только у записей каталога: " + entity.getClass().getSimpleName()));
    }

    private static String quote(String table) {
        return '"' + table + '"';
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    private record BaseRow(String baseUrl, boolean hidden) {
    }
}
