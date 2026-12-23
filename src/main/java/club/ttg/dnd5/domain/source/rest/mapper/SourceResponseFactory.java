package club.ttg.dnd5.domain.source.rest.mapper;

import club.ttg.dnd5.domain.common.rest.dto.NameResponse;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.dto.base.SourceResponse;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Источник для бейджа — в том же виде, что {@code BaseMapping.BaseSourceMapping}, без страницы. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SourceResponseFactory {

    public static SourceResponse of(Source source) {
        NameResponse name = new NameResponse();
        name.setName(source.getName());
        name.setEnglish(source.getEnglish());
        name.setLabel(source.getAcronym());

        NameResponse group = new NameResponse();
        if (source.getOfficiality() != null) {
            group.setName(source.getOfficiality().getGroup());
            group.setLabel(source.getOfficiality().getLabel());
        }

        return SourceResponse.builder().name(name).group(group).build();
    }
}
