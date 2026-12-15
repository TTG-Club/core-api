package club.ttg.dnd5.domain.glossary.service;

import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.domain.common.rest.dto.SourceRequest;

import club.ttg.dnd5.domain.glossary.model.Glossary;
import club.ttg.dnd5.domain.glossary.repository.GlossaryRepository;
import club.ttg.dnd5.domain.glossary.rest.dto.GlossaryDetailedResponse;
import club.ttg.dnd5.domain.glossary.rest.dto.GlossaryShortResponse;
import club.ttg.dnd5.domain.glossary.rest.dto.GlossaryQueryRequest;
import club.ttg.dnd5.domain.glossary.rest.dto.create.GlossaryRequest;
import club.ttg.dnd5.domain.glossary.rest.mapper.GlossaryMapper;
import club.ttg.dnd5.domain.revision.model.RevisionOperation;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;

import club.ttg.dnd5.exception.EntityExistException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GlossaryService {
    public static final String REVISION_ENTITY_TYPE = "glossary";

    private final GlossaryRepository glossaryRepository;
    private final SourceService sourceService;
    private final GlossaryMapper glossaryMapper;
    private final GlossaryQueryDslSearchService glossaryQueryDslSearchService;
    private final EntityRevisionService revisionService;
    private final EntityVersionService entityVersionService;

    public List<GlossaryShortResponse> search(final GlossaryQueryRequest request) {
        var predicate = GlossaryPredicateBuilder.build(request);
        return glossaryQueryDslSearchService.search(predicate, request.getPage(), request.getPageSize()).stream()
                .map(glossaryMapper::toShort)
                .collect(Collectors.toList());
    }

    @Transactional
    @CacheEvict(cacheNames = "countAllMaterials")
    public String save(GlossaryRequest glossaryRequest) {
        if (glossaryRepository.existsById(glossaryRequest.getUrl())) {
            throw new EntityExistException(String.format("Статья глоссария с url %s уже существует",
                    glossaryRequest.getUrl()));
        }

        Source source = Optional.ofNullable(glossaryRequest.getSource())
                .map(SourceRequest::getUrl)
                .map(sourceService::findByUrl)
                .orElse(null);

        Glossary glossary = glossaryMapper.toEntity(glossaryRequest, source);
        glossary = glossaryRepository.save(glossary);

        revisionService.record(REVISION_ENTITY_TYPE, glossary.getUrl(), RevisionOperation.CREATE,
                findFormByUrl(glossary.getUrl()));
        return glossary.getUrl();
    }

    @Transactional
    public String update(String url, GlossaryRequest request) {
        Glossary existingGlossary = glossaryRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Glossary with url %s not found", url)));

        Source source = Optional.ofNullable(request.getSource())
                .map(SourceRequest::getUrl)
                .map(sourceService::findByUrl)
                .orElse(null);

        if (url.equals(request.getUrl())) {
            glossaryMapper.updateEntity(request, source, existingGlossary);
            glossaryRepository.save(existingGlossary);
            revisionService.record(REVISION_ENTITY_TYPE, existingGlossary.getUrl(), RevisionOperation.UPDATE,
                    findFormByUrl(existingGlossary.getUrl()));
            return existingGlossary.getUrl();
        }

        if (glossaryRepository.existsById(request.getUrl())) {
            throw new EntityExistException(String.format("Статья глоссария с url %s уже существует", request.getUrl()));
        }
        glossaryRepository.deleteById(url);
        glossaryRepository.flush();
        Glossary renamed = glossaryRepository.save(glossaryMapper.toEntity(request, source));
        entityVersionService.moveVersions(renamed, url);
        String savedUrl = renamed.getUrl();
        revisionService.record(REVISION_ENTITY_TYPE, savedUrl, RevisionOperation.UPDATE, findFormByUrl(savedUrl));
        return savedUrl;
    }

    @Transactional
    @CacheEvict(cacheNames = "countAllMaterials")
    public void delete(String url) {
        Glossary existingGlossary = glossaryRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Glossary with url %s not found", url)));

        existingGlossary.setHiddenEntity(true);
        glossaryRepository.save(existingGlossary);
        revisionService.record(REVISION_ENTITY_TYPE, url, RevisionOperation.DELETE, findFormByUrl(url));
    }

    public GlossaryDetailedResponse findByUrl(String url) {
        Glossary glossary = glossaryRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Glossary with url %s not found", url)));

        return glossaryMapper.toDetail(glossary);
    }

    public boolean existOrThrow(String url) {
        if (!glossaryRepository.existsById(url)) {
            throw new EntityNotFoundException(String.format("Glossary with url %s does not exist", url));
        }
        return true;
    }

    public GlossaryDetailedResponse findDetailedByUrl(String url) {
        Glossary glossary = glossaryRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Glossary with url %s not found", url)));

        return glossaryMapper.toDetail(glossary);
    }

    public GlossaryRequest findFormByUrl(String url) {
        Glossary glossary = glossaryRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Glossary with url %s not found", url)));

        return glossaryMapper.toRequest(glossary);
    }

    public GlossaryDetailedResponse preview(final GlossaryRequest request) {
        var book = sourceService.findByUrl(request.getSource().getUrl());
        return glossaryMapper.toDetail(glossaryMapper.toEntity(request, book));
    }
}
