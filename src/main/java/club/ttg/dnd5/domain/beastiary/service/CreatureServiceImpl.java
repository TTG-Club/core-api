package club.ttg.dnd5.domain.beastiary.service;

import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.item.service.EquipmentNameResolver;
import club.ttg.dnd5.domain.beastiary.model.Creature;
import club.ttg.dnd5.domain.beastiary.repository.CreatureRepository;
import club.ttg.dnd5.domain.beastiary.rest.dto.CreatureDetailResponse;
import club.ttg.dnd5.domain.beastiary.rest.dto.CreatureRequest;
import club.ttg.dnd5.domain.beastiary.rest.dto.CreatureQueryRequest;
import club.ttg.dnd5.domain.beastiary.rest.dto.CreatureShortResponse;
import club.ttg.dnd5.domain.beastiary.rest.mapper.CreatureMapper;
import club.ttg.dnd5.dto.base.filters.FilterIdUtils;
import club.ttg.dnd5.domain.filter.model.FilterHashCategory;
import club.ttg.dnd5.domain.filter.service.FilterHashService;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.domain.common.dictionary.Alignment;
import club.ttg.dnd5.domain.common.model.Gallery;
import club.ttg.dnd5.domain.common.model.SectionType;
import club.ttg.dnd5.domain.common.repository.GalleryRepository;

import club.ttg.dnd5.domain.filter.model.FilterHashMapping;
import club.ttg.dnd5.domain.filter.repository.FilterHashMappingRepository;
import club.ttg.dnd5.domain.revision.model.RevisionOperation;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import org.springframework.util.StringUtils;
import club.ttg.dnd5.exception.EntityExistException;
import club.ttg.dnd5.exception.EntityNotFoundException;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.annotation.Secured;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;

@RequiredArgsConstructor
@Service
public class CreatureServiceImpl implements CreatureService {
    public static final String REVISION_ENTITY_TYPE = "creature";

    private final CreatureRepository creatureRepository;
    private final CreatureQueryDslSearchService creatureQueryDslSearchService;
    private final SourceService sourceService;
    private final GalleryRepository galleryRepository;
    private final CreatureMapper creatureMapper;
    private final FilterHashMappingRepository filterHashMappingRepository;
    private final FilterHashService filterHashService;
    private final EntityRevisionService revisionService;
    private final EquipmentNameResolver equipmentNameResolver;
    private final EntityVersionService entityVersionService;

    @Override
    public Boolean existOrThrow(final String url) {
        if (!creatureRepository.existsById(url)) {
            throw new EntityNotFoundException(String.format("Существо с url %s не существует", url));
        }
        return true;
    }

    @Override
    public List<CreatureShortResponse> search(final CreatureQueryRequest request)
    {
        // Резолв хэшей traits → оригинальные значения
        var traitValues = resolveHashes(request.getTraits());
        // Резолв хэшей tags → оригинальные значения
        var tagValues = resolveTagHashes(request.getTag());

        var predicate = CreaturePredicateBuilder.build(request, traitValues, tagValues);
        return creatureQueryDslSearchService.searchListItems(predicate, request.getPage(), request.getPageSize(),
                        request.getGrouping(), request.getSorting())
                .stream()
                .map(creatureMapper::toShort)
                .toList();
    }

    private List<String> resolveHashes(final club.ttg.dnd5.dto.base.filters.QueryFilter<String> filter)
    {
        if (filter == null || !filter.isActive() || filter.getValues() == null || filter.getValues().isEmpty())
        {
            return List.of();
        }
        var resolved = filterHashMappingRepository.findAllByHashIn(filter.getValues())
                .stream()
                .map(FilterHashMapping::getValue)
                .collect(java.util.stream.Collectors.toList());

        for (String val : filter.getValues()) {
            if (val.length() != 8) {
                resolved.add(val);
            }
        }
        return resolved;
    }

    /**
     * Теги типа по хэшам из запроса. Сначала — по таблице соответствий, а чего в ней нет,
     * находится среди тегов самих существ.
     *
     * <p>В таблицу тег попадает только при сохранении существа через форму сайта. Записи,
     * залитые скриптами или перенесённые из другой базы, её не пополняют, а список фильтра
     * для такого тега всё равно выдаёт вычисленный хэш. Без второго шага хэш не находился,
     * условие по тегу пропускалось, и фильтр возвращал весь бестиарий.</p>
     *
     * @param filter фильтр по тегам из запроса.
     * @return названия тегов; пусто — фильтр не задан.
     */
    private List<String> resolveTagHashes(final club.ttg.dnd5.dto.base.filters.QueryFilter<String> filter)
    {
        if (filter == null || !filter.isActive() || filter.getValues() == null || filter.getValues().isEmpty())
        {
            return List.of();
        }

        java.util.Map<String, String> tagsByHash = new java.util.HashMap<>();
        for (FilterHashMapping mapping : filterHashMappingRepository.findAllByHashIn(filter.getValues()))
        {
            tagsByHash.put(mapping.getHash(), mapping.getValue());
        }

        boolean hasUnknownHash = filter.getValues().stream()
                .anyMatch(value -> value.length() == FilterIdUtils.SHORT_HASH_LENGTH && !tagsByHash.containsKey(value));
        if (hasUnknownHash)
        {
            tagsByComputedHash(creatureRepository.findDistinctTags()).forEach(tagsByHash::putIfAbsent);
        }

        List<String> resolved = new java.util.ArrayList<>();
        for (String value : filter.getValues())
        {
            if (value.length() != FilterIdUtils.SHORT_HASH_LENGTH)
            {
                resolved.add(value);
            }
            else if (tagsByHash.containsKey(value))
            {
                resolved.add(tagsByHash.get(value));
            }
        }
        return resolved;
    }

    /**
     * Хэши тегов, вычисленные по самим тегам, — тем же правилом, что в списке фильтра
     * ({@code CreatureFilterService}): строка тегов делится по запятым, края обрезаются.
     *
     * @param tagTexts строки тегов существ, по одной на существо.
     * @return тег по его хэшу.
     */
    static java.util.Map<String, String> tagsByComputedHash(final java.util.Collection<String> tagTexts)
    {
        java.util.Map<String, String> tagsByHash = new java.util.HashMap<>();
        for (String tagText : tagTexts)
        {
            if (tagText == null)
            {
                continue;
            }
            for (String tag : tagText.split(","))
            {
                String trimmed = tag.trim();
                if (!trimmed.isEmpty())
                {
                    tagsByHash.putIfAbsent(FilterIdUtils.shortHash(trimmed), trimmed);
                }
            }
        }
        return tagsByHash;
    }

    @Override
    public CreatureDetailResponse findDetailedByUrl(final String url) {
        var response = creatureMapper.toDetail(findByUrl(url));
        equipmentNameResolver.resolveItemNames(response.getInventory());
        response.setGallery(galleryRepository.findAllByUrlAndType(url, SectionType.BESTIARY)
                .stream()
                .map(Gallery::getImage)
                .toList());
        return response;
    }

    @Override
    public CreatureRequest findFormByUrl(final String url) {
        var request = creatureMapper.toRequest(findByUrl(url));
        request.setGallery(galleryRepository.findAllByUrlAndType(request.getUrl(), SectionType.BESTIARY)
                .stream()
                .map(Gallery::getImage)
                .toList());
        return request;
    }

    @Secured({"ADMIN", "MODERATOR"})
    @Transactional
    @Override
    public String save(final CreatureRequest request) {
        if (creatureRepository.existsById(request.getUrl())) {
            throw new EntityExistException(String.format("Существо с url %s уже существует", request.getUrl()));
        }
        if (request.getAlignment() == null) {
            request.setAlignment(Alignment.WITHOUT);
        }
        saveGallery(request.getUrl(), request.getGallery());
        var book = sourceService.findByUrl(request.getSource().getUrl());
        var creature = creatureMapper.toEntity(request, book);
        persistTagHash(creature);
        String url = creatureRepository.save(creature).getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, url, RevisionOperation.CREATE, findFormByUrl(url));
        return url;
    }

    @Secured({"ADMIN", "MODERATOR"})
    @Transactional
    @Override
    public String update(final String url, final CreatureRequest request) {
        var existing = findByUrl(url);
        var book = sourceService.findByUrl(request.getSource().getUrl());

        galleryRepository.deleteByUrlAndType(url, SectionType.BESTIARY);

        if (url.equals(request.getUrl())) {
            creatureMapper.updateEntity(request, book, existing);
            saveGallery(request.getUrl(), request.getGallery());
            persistTagHash(existing);
            String savedUrl = creatureRepository.save(existing).getUrl();
            revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.UPDATE, findFormByUrl(savedUrl));
            return savedUrl;
        }

        if (creatureRepository.existsById(request.getUrl())) {
            throw new EntityExistException(String.format("Существо с url %s уже существует", request.getUrl()));
        }
        creatureRepository.deleteById(url);
        creatureRepository.flush();
        var creature = creatureMapper.toEntity(request, book);

        saveGallery(request.getUrl(), request.getGallery());
        persistTagHash(creature);
        String savedUrl = creatureRepository.save(creature).getUrl();
        entityVersionService.moveVersions(creature, url);
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.UPDATE, findFormByUrl(savedUrl));
        return savedUrl;
    }

    @Secured({"ADMIN", "MODERATOR"})
    @Transactional
    @Override
    public String delete(final String url) {
        Creature existing = findByUrl(url);
        existing.setHiddenEntity(true);
        String savedUrl = creatureRepository.save(existing).getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.DELETE, findFormByUrl(savedUrl));
        return savedUrl;
    }

    @Override
    public CreatureDetailResponse preview(final CreatureRequest request) {
        var book = sourceService.findByUrOptional(request.getSource().getUrl());
        if (book.isPresent()) {
            return creatureMapper.toDetail(creatureMapper.toEntity(request, book.get()));
        }
        return creatureMapper.toDetail(creatureMapper.toEntity(request, null));
    }

    private void saveGallery(String url, List<String> gallery) {
        if (!CollectionUtils.isEmpty(gallery)) {
            gallery.forEach(
                    image -> galleryRepository.save(Gallery.builder()
                            .url(url)
                            .type(SectionType.BESTIARY)
                            .image(image)
                            .build()));
        }
    }

    private void persistTagHash(final Creature creature)
    {
        if (creature.getTypes() != null && StringUtils.hasText(creature.getTypes().getText()))
        {
             java.util.Arrays.stream(creature.getTypes().getText().split(","))
                    .map(String::trim)
                    .filter(t -> !t.isEmpty())
                    .forEach(tag -> filterHashService.ensureHash(FilterHashCategory.TAG, tag.toLowerCase()));
        }
    }

    private Creature findByUrl(String url) {
        return creatureRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Существо с URL: %s не существует", url)));
    }
}
