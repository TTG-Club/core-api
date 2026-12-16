package club.ttg.dnd5.domain.spell.service;

import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.service.ClassService;
import club.ttg.dnd5.domain.common.rest.dto.SourceRequest;
import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.feat.model.Feat;
import club.ttg.dnd5.domain.feat.service.FeatService;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.service.SourceSavedFilterService;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.domain.species.model.Species;
import club.ttg.dnd5.domain.species.service.SpeciesService;
import club.ttg.dnd5.domain.spell.model.Spell;
import club.ttg.dnd5.domain.spell.repository.SpellRepository;
import club.ttg.dnd5.domain.spell.rest.dto.SpellAffiliationDto;
import club.ttg.dnd5.domain.spell.rest.dto.SpellDetailedResponse;
import club.ttg.dnd5.domain.spell.rest.dto.SpellQueryRequest;
import club.ttg.dnd5.domain.spell.rest.dto.SpellShortResponse;
import club.ttg.dnd5.domain.spell.rest.dto.create.CreateAffiliationRequest;
import club.ttg.dnd5.domain.spell.rest.dto.create.SpellRequest;
import club.ttg.dnd5.domain.spell.rest.mapper.SpellMapper;
import club.ttg.dnd5.domain.revision.model.RevisionOperation;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import club.ttg.dnd5.exception.EntityExistException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SpellService
{
    /** Тип сущности в единой таблице истории изменений. */
    public static final String REVISION_ENTITY_TYPE = "spell";

    private final ClassService classService;
    private final SpeciesService speciesService;
    private final FeatService featService;
    private final SourceService sourceService;
    private final SpellRepository spellRepository;
    private final SpellMapper spellMapper;
    private final SpellQueryDslSearchService spellQueryDslSearchService;
    private final SourceSavedFilterService sourceSavedFilterService;
    private final SpellShortAssembler spellShortAssembler;
    private final EntityRevisionService revisionService;
    private final EntityVersionService entityVersionService;

    public boolean existOrThrow(String url)
    {
        if (!spellRepository.existsById(url))
        {
            throw new EntityNotFoundException(String.format("Заклинание с url %s не существует", url));
        }

        return true;
    }

    @Transactional(readOnly = true)
    public List<SpellShortResponse> search(final SpellQueryRequest request)
    {
        var classUrls = request.getClassName() != null
                && request.getClassName().isActive()
                && request.getClassName().getValues() != null
                ? request.getClassName().getValues()
                : List.<String>of();

        var subclassUrls = request.getSubclassName() != null
                && request.getSubclassName().isActive()
                && request.getSubclassName().getValues() != null
                ? request.getSubclassName().getValues()
                : List.<String>of();

        var predicate = SpellPredicateBuilder.build(request, classUrls, subclassUrls);

        return spellShortAssembler.toShort(
                spellQueryDslSearchService.search(predicate, request.getPage(), request.getPageSize(),
                        request.getGrouping(), request.getSorting()));
    }

    @Transactional(readOnly = true)
    public SpellDetailedResponse findDetailedByUrl(String url)
    {
        Spell spell = getDetailedByUrl(url);
        SpellDetailedResponse response = spellMapper.toDetail(spell);
        filterAffiliationsBySavedSources(response);
        return response;
    }

    @Transactional(readOnly = true)
    public SpellRequest findFormByUrl(final String url)
    {
        return spellMapper.toRequest(getFormByUrl(url));
    }

    public Spell getByUrl(String url)
    {
        return spellRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("Заклинание с url %s не существует", url)
                ));
    }

    @Transactional(readOnly = true)
    public Spell getDetailedByUrl(String url)
    {
        return spellRepository.findDetailedByUrl(url)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("Заклинание с url %s не существует", url)
                ));
    }

    @Transactional(readOnly = true)
    public Spell getFormByUrl(String url)
    {
        return spellRepository.findFormByUrl(url)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("Заклинание с url %s не существует", url)
                ));
    }

    public boolean existsByUrl(String url)
    {
        return spellRepository.existsById(url);
    }

    @Transactional
    @CacheEvict(cacheNames = "countAllMaterials")
    public String save(SpellRequest request)
    {
        if (existsByUrl(request.getUrl()))
        {
            throw new EntityExistException(String.format("Заклинание с url %s уже существует", request.getUrl()));
        }

        Set<CharacterClass> classes = getClasses(request);
        Set<CharacterClass> subclasses = getSubclasses(request);
        Set<Species> species = getSpecieses(request);
        Set<Species> lineages = getLineages(request);
        Set<Feat> feats = getFeats(request);

        Source source = Optional.ofNullable(request.getSource())
                .map(SourceRequest::getUrl)
                .map(sourceService::findReferenceByUrl)
                .orElse(null);

        Spell spell = spellMapper.toEntity(request, source, classes, subclasses, species, lineages, feats);
        spell.setUpcastable(spell.getLevel() > 0 && StringUtils.hasText(spell.getUpper()));
        SpellDamageTypes.addFromFormulas(spell.getEffect());

        Spell saved = spellRepository.save(spell);
        revisionService.record(REVISION_ENTITY_TYPE, saved.getUrl(), RevisionOperation.CREATE,
                spellMapper.toRequest(saved));
        return saved.getUrl();
    }

    private Set<CharacterClass> getClasses(SpellRequest request)
    {
        return Optional.ofNullable(request.getAffiliations())
                .map(CreateAffiliationRequest::getClasses)
                .map(classService::findAllById)
                .orElseGet(Collections::emptySet);
    }

    private Set<CharacterClass> getSubclasses(SpellRequest request)
    {
        return Optional.ofNullable(request.getAffiliations())
                .map(CreateAffiliationRequest::getSubclasses)
                .map(classService::findAllById)
                .orElseGet(Collections::emptySet);
    }

    private Set<Species> getSpecieses(SpellRequest request)
    {
        return Optional.ofNullable(request.getAffiliations())
                .map(CreateAffiliationRequest::getSpecies)
                .map(speciesService::findAllById)
                .orElseGet(Collections::emptySet);
    }

    private Set<Species> getLineages(SpellRequest request)
    {
        return Optional.ofNullable(request.getAffiliations())
                .map(CreateAffiliationRequest::getLineages)
                .map(speciesService::findAllById)
                .orElseGet(Collections::emptySet);
    }

    private Set<Feat> getFeats(SpellRequest request)
    {
        return Optional.ofNullable(request.getAffiliations())
                .map(CreateAffiliationRequest::getFeats)
                .map(featService::findAllById)
                .orElseGet(Collections::emptySet);
    }

    @Transactional
    public String update(String oldUrl, @Valid SpellRequest request)
    {
        Spell existingSpell = spellRepository.findForUpdateByUrl(oldUrl)
                .orElseThrow(() -> new EntityNotFoundException(
                        String.format("Заклинание с url %s не существует", oldUrl)
                ));

        Set<Species> species = getSpecieses(request);
        Set<Species> lineages = getLineages(request);
        Set<CharacterClass> classes = getClasses(request);
        Set<CharacterClass> subclasses = getSubclasses(request);
        Set<Feat> feats = getFeats(request);

        Source source = Optional.ofNullable(request.getSource())
                .map(SourceRequest::getUrl)
                .map(sourceService::findReferenceByUrl)
                .orElse(null);

        if (!oldUrl.equals(request.getUrl()))
        {
            if (existsByUrl(request.getUrl()))
            {
                throw new EntityExistException(String.format("Заклинание с url %s уже существует", request.getUrl()));
            }

            // Смена url пересоздаёт запись, а вместе с ней и связи: уровень врождённого
            // заклинания у вида при переименовании заклинания вернётся к первому.
            spellRepository.deleteById(oldUrl);
            spellRepository.flush();

            Spell spell = spellMapper.toEntity(request, source, classes, subclasses, species, lineages, feats);
            spell.setUpcastable(spell.getLevel() > 0 && StringUtils.hasText(spell.getUpper()));
            SpellDamageTypes.addFromFormulas(spell.getEffect());
            Spell renamed = spellRepository.save(spell);
            entityVersionService.moveVersions(renamed, oldUrl);
            // Переименование (смена url): фиксируем удаление старой записи и новую версию под новым url.
            revisionService.record(REVISION_ENTITY_TYPE, oldUrl, RevisionOperation.DELETE,
                    spellMapper.toRequest(renamed));
            revisionService.record(REVISION_ENTITY_TYPE, renamed.getUrl(), RevisionOperation.UPDATE,
                    spellMapper.toRequest(renamed));
            return renamed.getUrl();
        }

        spellMapper.updateEntity(existingSpell, request);
        existingSpell.setSource(source);

        var affiliations = request.getAffiliations();

        if (affiliations != null)
        {
            // Виды и происхождения правятся на месте, а не заменой набора: их таблица
            // связи общая с врождёнными заклинаниями вида и несёт чужой уровень.
            if (affiliations.getSpecies() != null)
            {
                existingSpell.setSpeciesAffiliation(
                        syncAffiliation(existingSpell.getSpeciesAffiliation(), species));
            }

            if (affiliations.getLineages() != null)
            {
                existingSpell.setLineagesAffiliation(
                        syncAffiliation(existingSpell.getLineagesAffiliation(), lineages));
            }

            if (affiliations.getClasses() != null)
            {
                existingSpell.setClassAffiliation(classes);
            }

            if (affiliations.getSubclasses() != null)
            {
                existingSpell.setSubclassAffiliation(subclasses);
            }

            if (affiliations.getFeats() != null)
            {
                existingSpell.setFeatAffiliation(feats);
            }
        }

        existingSpell.setUpcastable(existingSpell.getLevel() > 0 && StringUtils.hasText(existingSpell.getUpper()));
        SpellDamageTypes.addFromFormulas(existingSpell.getEffect());

        revisionService.record(REVISION_ENTITY_TYPE, existingSpell.getUrl(), RevisionOperation.UPDATE,
                spellMapper.toRequest(existingSpell));
        return existingSpell.getUrl();
    }

    @Transactional
    @CacheEvict(cacheNames = "countAllMaterials")
    public void delete(String url)
    {
        Spell existingSpell = getByUrl(url);
        existingSpell.setHiddenEntity(true);
        spellRepository.save(existingSpell);
        revisionService.record(REVISION_ENTITY_TYPE, url, RevisionOperation.DELETE,
                spellMapper.toRequest(getFormByUrl(url)));
    }

    public SpellDetailedResponse preview(final SpellRequest request)
    {
        var book = sourceService.findByUrl(request.getSource().getUrl());
        Set<CharacterClass> classes = getClasses(request);
        Set<CharacterClass> subclasses = getSubclasses(request);
        Set<Species> species = getSpecieses(request);
        Set<Species> lineages = getLineages(request);
        Set<Feat> feats = getFeats(request);

        return spellMapper.toDetail(
                spellMapper.toEntity(request, book, classes, subclasses, species, lineages, feats)
        );
    }

    /**
     * Приводит набор связей к запрошенному, правя существующую коллекцию, а не
     * подменяя её новой.
     *
     * <p>Разница не косметическая: подменённую коллекцию Hibernate считает выброшенной
     * и переписывает все строки связи заново, а таблица связи с видами общая с их
     * врождёнными заклинаниями и несёт чужую колонку {@code required_level} — уровень
     * терялся бы у связей, которые никто не менял. Правка на месте трогает только
     * разницу, и уцелевшая строка остаётся нетронутой вместе с уровнем.</p>
     *
     * @param current коллекция сущности; {@code null} — связей ещё нет.
     * @param wanted  набор из запроса.
     * @return коллекцию, которую следует записать в сущность.
     */
    private Set<Species> syncAffiliation(Set<Species> current, Set<Species> wanted)
    {
        if (current == null)
        {
            return new LinkedHashSet<>(wanted);
        }

        Set<String> wantedUrls = wanted.stream().map(Species::getUrl).collect(Collectors.toSet());
        current.removeIf(item -> !wantedUrls.contains(item.getUrl()));

        Set<String> currentUrls = current.stream().map(Species::getUrl).collect(Collectors.toSet());
        wanted.stream()
                .filter(item -> !currentUrls.contains(item.getUrl()))
                .forEach(current::add);

        return current;
    }

    private void filterAffiliationsBySavedSources(SpellDetailedResponse response)
    {
        if (response == null || response.getAffiliation() == null)
        {
            return;
        }

        var sources = sourceSavedFilterService.getSavedSources();
        var affiliation = response.getAffiliation();

        if (affiliation.getClasses() != null)
        {
            affiliation.setClasses(
                    filterAffiliationsBySources(affiliation.getClasses(), sources)
            );
        }

        if (affiliation.getSubclasses() != null)
        {
            affiliation.setSubclasses(
                    filterAffiliationsBySources(affiliation.getSubclasses(), sources)
            );
        }

        if (affiliation.getSpecies() != null)
        {
            affiliation.setSpecies(
                    filterAffiliationsBySources(affiliation.getSpecies(), sources)
            );
        }

        if (affiliation.getLineages() != null)
        {
            affiliation.setLineages(
                    filterAffiliationsBySources(affiliation.getLineages(), sources)
            );
        }

        if (affiliation.getFeats() != null)
        {
            affiliation.setFeats(
                    filterAffiliationsBySources(affiliation.getFeats(), sources)
            );
        }
    }

    private Set<SpellAffiliationDto> filterAffiliationsBySources(Set<SpellAffiliationDto> affiliations, Set<String> sources)
    {
        return affiliations.stream()
                .filter(item -> item != null && item.getSource() != null)
                .filter(item -> sources.contains(item.getSource()))
                .collect(Collectors.toCollection(() -> new TreeSet<>(SpellAffiliationDto.BY_NAME_THEN_SOURCE)));
    }
}
