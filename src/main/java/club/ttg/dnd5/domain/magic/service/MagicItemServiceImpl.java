package club.ttg.dnd5.domain.magic.service;

import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.item.model.Item;
import club.ttg.dnd5.domain.item.repository.ItemRepository;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.domain.magic.model.MagicItem;
import club.ttg.dnd5.domain.magic.repository.MagicItemRepository;
import club.ttg.dnd5.domain.magic.rest.dto.MagicItemDetailResponse;
import club.ttg.dnd5.domain.magic.rest.dto.MagicItemRequest;
import club.ttg.dnd5.domain.magic.rest.dto.MagicItemShortResponse;
import club.ttg.dnd5.domain.magic.rest.mapper.MagicItemMapper;
import club.ttg.dnd5.domain.revision.model.RevisionOperation;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import club.ttg.dnd5.exception.EntityExistException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;

@RequiredArgsConstructor
@Service
public class MagicItemServiceImpl implements MagicItemService {

    public static final String REVISION_ENTITY_TYPE = "magicItem";

    private final MagicItemRepository magicItemRepository;
    private final MagicItemMapper magicItemMapper;
    private final MagicItemQueryDslSearchService magicItemQueryDslSearchService;
    private final SourceService sourceService;
    private final ItemRepository itemRepository;
    private final EntityRevisionService revisionService;
    private final EntityVersionService entityVersionService;


    @Override
    public boolean existsByUrl(String url) {
        if (!magicItemRepository.existsById(url)) {
            throw new EntityNotFoundException("Предмет не найден по URL: " + url);
        }
        return true;
    }

    @Override
    public MagicItemDetailResponse getItem(String url) {
        return magicItemMapper.toDetail(findByUrl(url));
    }

    @Override
    public MagicItemRequest findFormByUrl(final String url) {
        return magicItemMapper.toRequest(findByUrl(url));
    }



    @Transactional
    @Override
    @CacheEvict(cacheNames = "countAllMaterials")
    public String addItem(MagicItemRequest request) {
        exist(request.getUrl());
        var source = sourceService.findByUrl(request.getSource().getUrl());
        var entity = magicItemMapper.toEntity(request, source, resolveItems(request.getItems()));
        String url = magicItemRepository.save(entity).getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, url, RevisionOperation.CREATE, findFormByUrl(url));
        return url;
    }

    @Transactional
    @Override
    public String updateItem(String url, MagicItemRequest request) {
        var source = sourceService.findByUrl(request.getSource().getUrl());
        var linkedItems = resolveItems(request.getItems());

        if (url.equals(request.getUrl())) {
            var existing = findByUrl(url);
            magicItemMapper.updateEntity(request, source, linkedItems, existing);
            magicItemRepository.save(existing);
            // Изменение только связей (ManyToMany — отдельная join-таблица) не помечает саму сущность
            // изменённой, поэтому @UpdateTimestamp не срабатывает и дельта VTTG (/changes) пропускает правку.
            // Явно обновляем метку времени, чтобы предмет попал в выгрузку.
            magicItemRepository.touchUpdatedAt(url, Instant.now());
            revisionService.record(REVISION_ENTITY_TYPE, url, RevisionOperation.UPDATE, findFormByUrl(url));
            return url;
        }

        findByUrl(url);
        exist(request.getUrl());
        magicItemRepository.deleteById(url);
        magicItemRepository.flush();
        var entity = magicItemMapper.toEntity(request, source, linkedItems);
        String savedUrl = magicItemRepository.save(entity).getUrl();
        entityVersionService.moveVersions(entity, url);
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.UPDATE, findFormByUrl(savedUrl));
        return savedUrl;
    }

    @Transactional
    @Override
    @CacheEvict(cacheNames = "countAllMaterials")
    public String delete(String url) {
        var item = findByUrl(url);
        item.setHiddenEntity(true);
        String savedUrl = magicItemRepository.save(item).getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.DELETE, findFormByUrl(savedUrl));
        return savedUrl;
    }

    private void exist(String url) {
        if (magicItemRepository.existsById(url)) {
            throw new EntityExistException(String.format("Магический предмет с url %s уже существует", url));
        }
    }

    private MagicItem findByUrl(String url) {
        return magicItemRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException("Предмет не найден по URL: " + url));
    }

    public MagicItemDetailResponse preview(final MagicItemRequest request) {
        var source = sourceService.findByUrl(request.getSource().getUrl());
        return magicItemMapper.toDetail(magicItemMapper.toEntity(request, source, resolveItems(request.getItems())));
    }

    /** Разрешает URL связанных немагических предметов в сущности; отсутствующие тихо отбрасываются. */
    private Set<Item> resolveItems(final List<String> urls) {
        if (urls == null || urls.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(itemRepository.findAllById(urls));
    }

    @Override
    public Collection<MagicItemShortResponse> search(final club.ttg.dnd5.domain.magic.rest.dto.MagicItemQueryRequest request)
    {
        var predicate = MagicItemPredicateBuilder.build(request);
        return magicItemQueryDslSearchService.search(predicate, request.getPage(), request.getPageSize())
                .stream()
                .map(magicItemMapper::toShort)
                .toList();
    }
}
