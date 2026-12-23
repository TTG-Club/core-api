package club.ttg.dnd5.domain.character_class.service;

import club.ttg.dnd5.domain.character_class.model.mechanics.ClassMechanics;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureDto;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassFeatureOptionDto;
import club.ttg.dnd5.domain.common.rest.dto.FeatSpellListGroupResponse;
import club.ttg.dnd5.domain.common.rest.dto.GrantedSpellResponse;
import club.ttg.dnd5.domain.common.service.GrantedSpellResolver;
import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.spell.rest.dto.SpellShortResponse;
import java.util.Collection;
import java.util.Objects;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassAbilityImprovementResponse;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassProficiencyDto;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassQueryRequest;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.service.SourceSavedFilterService;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.domain.character_class.model.CasterType;
import club.ttg.dnd5.domain.character_class.model.CharacterClassListItem;
import club.ttg.dnd5.domain.character_class.repository.ClassListItemRepository;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.model.ClassTableColumn;
import club.ttg.dnd5.domain.character_class.model.CounterTableColumns;
import club.ttg.dnd5.domain.character_class.repository.ClassRepository;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassDetailedResponse;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassRequest;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassShortResponse;
import club.ttg.dnd5.domain.character_class.rest.mapper.ClassMapper;
import club.ttg.dnd5.domain.common.model.Gallery;
import club.ttg.dnd5.domain.common.model.SectionType;
import club.ttg.dnd5.domain.common.repository.GalleryRepository;
import club.ttg.dnd5.domain.common.rest.dto.SourceRequest;
import club.ttg.dnd5.domain.common.rest.mapper.EquipmentMapping;
import club.ttg.dnd5.domain.common.url.EntityUrlHistoryRegistry;
import club.ttg.dnd5.domain.item.service.EquipmentNameResolver;
import club.ttg.dnd5.domain.revision.model.RevisionOperation;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityExistException;
import club.ttg.dnd5.exception.EntityNotFoundException;

import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@RequiredArgsConstructor
@Service
public class ClassService {

    public static final String REVISION_ENTITY_TYPE = "class";

    /** Раздел классов в истории адресов. */
    private static final String CLASSES_SECTION = "classes";

    private final ClassRepository classRepository;
    private final ClassMapper classMapper;
    private final ClassQueryDslSearchService classQueryDslSearchService;
    private final SourceService sourceService;
    private final GalleryRepository galleryRepository;
    private final SourceSavedFilterService sourceSavedFilterService;
    private final EntityRevisionService revisionService;
    private final EquipmentNameResolver equipmentNameResolver;
    private final EquipmentMapping equipmentMapping;
    private final GrantedSpellResolver grantedSpellResolver;
    private final ClassListItemRepository classListItemRepository;
    private final EntityUrlHistoryRegistry urlHistory;
    private final EntityVersionService entityVersionService;
    private final ClassFeatureOptionSourceResolver optionSourceResolver;

    public List<ClassShortResponse> search(ClassQueryRequest request) {
        var predicate = ClassPredicateBuilder.build(request);
        // Подклассы отсекает предикат, а не отбор над страницей: иначе они занимали бы
        // места В странице, и запрос первых тридцати записей отдавал бы четыре класса
        return toShortListItems(
                classQueryDslSearchService.searchListItems(predicate, request.getPage(), request.getPageSize()));
    }

    public List<ClassShortResponse> searchSubclasses(ClassQueryRequest request) {
        var predicate = ClassPredicateBuilder.buildSubclasses(request);
        return toShortListItems(
                classQueryDslSearchService.searchListItems(predicate, request.getPage(), request.getPageSize()));
    }

    public boolean exists(String url) {
        return classRepository.existsById(url);
    }

    public CharacterClass findByUrl(String url) {
        return classRepository.findById(url)
                .orElseThrow(() -> new EntityNotFoundException(String.format("Класс с url %s не существует", url)));
    }

    @Transactional
    public ClassDetailedResponse save(ClassRequest request)
    {
        if (exists(request.getUrl()))
        {
            throw new EntityExistException(String.format("Класс с url %s уже существует", request.getUrl()));
        }

        Set<CharacterClass> additionalParents = resolveAdditionalParents(request);
        CharacterClass toSave = classMapper.toEntity(request, getSource(request.getSource()));
        toSave.setParentUrl(request.getParentUrl());
        toSave.setAdditionalParents(additionalParents);

        if (request.getParentUrl() != null)
        {
            CharacterClass parent = findByUrl(request.getParentUrl());

            if (CollectionUtils.isEmpty(toSave.getPrimaryCharacteristics()))
            {
                toSave.setPrimaryCharacteristics(parent.getPrimaryCharacteristics());
            }
            if (CollectionUtils.isEmpty(toSave.getSavingThrows()))
            {
                toSave.setSavingThrows(parent.getSavingThrows());
            }
            if (toSave.getSkillProficiency() == null)
            {
                toSave.setSkillProficiency(parent.getSkillProficiency());
            }
        }

        saveGallery(request.getUrl(), request.getGallery());
        CharacterClass saved = classRepository.save(toSave);
        revisionService.record(REVISION_ENTITY_TYPE, saved.getUrl(), RevisionOperation.CREATE,
                findFormByUrl(saved.getUrl()));
        ClassDetailedResponse response = classMapper.toDetailedResponse(saved);
        response.setAvailableFor(availableFor(saved.getParentUrl() == null ? null : findByUrl(saved.getParentUrl()),
                saved.getAdditionalParents()));
        optionSourceResolver.resolve(response.getFeatures());
        fillCounterTableColumns(response, parentMechanics(saved));
        equipmentNameResolver.resolveNames(response.getStartingEquipment());
        return response;
    }

    @Transactional
    @CacheEvict(cacheNames = "countAllMaterials")
    public void delete(String url) {
        CharacterClass characterClass = findByUrl(url);
        characterClass.setHiddenEntity(true);
        classRepository.save(characterClass);
        revisionService.record(REVISION_ENTITY_TYPE, url, RevisionOperation.DELETE, findFormByUrl(url));
    }

    @Transactional
    public String update(String url, ClassRequest request) {
        CharacterClass existingClass = findByUrl(url);
        Set<CharacterClass> additionalParents = resolveAdditionalParents(request);
        Set<CharacterClass> previousParents = new HashSet<>(existingClass.getAdditionalParents());

        if (!existingClass.getUrl().equals(request.getUrl())) {
            if (exists(request.getUrl())) {
                throw new EntityExistException(String.format("Класс с url %s уже существует", request.getUrl()));
            }
            // Чужие подклассы, привязанные к классу, удаление строки унесло бы каскадом:
            // запоминаем их и привязываем к записи под новым адресом
            Set<CharacterClass> linkedSubclasses = new HashSet<>(existingClass.getLinkedSubclasses());
            linkedSubclasses.forEach(subclass -> subclass.getAdditionalParents().remove(existingClass));
            classRepository.delete(existingClass);
            classRepository.flush();
            var saved = classMapper.toEntity(request, getSource(request.getSource()));
            saved.setParentUrl(request.getParentUrl());
            saved.setAdditionalParents(additionalParents);
            CharacterClass renamed = classRepository.save(saved);
            entityVersionService.moveVersions(renamed, url);
            linkedSubclasses.forEach(subclass -> subclass.getAdditionalParents().add(renamed));
        } else {
            existingClass.setParentUrl(request.getParentUrl());
            classMapper.updateEntity(existingClass,
                    request,
                    getSource(request.getSource())
            );
            if (!previousParents.equals(additionalParents)) {
                existingClass.getAdditionalParents().clear();
                existingClass.getAdditionalParents().addAll(additionalParents);
                // Правка одной коллекции запись не пачкает, и выгрузка VTTG не узнала бы,
                // что класс, получивший подкласс, надо отдать заново
                existingClass.setUpdatedAt(Instant.now());
            }
        }

        // Класс, у которого подкласс отвязали, тоже изменился для выгрузки VTTG: подкласс
        // из его записи пропал, а связи, по которой его нашёл бы запрос изменений, уже нет
        previousParents.stream()
                .filter(parent -> !additionalParents.contains(parent))
                .forEach(parent -> parent.setUpdatedAt(Instant.now()));

        galleryRepository.deleteByUrlAndType(url, SectionType.CLASS);

        saveGallery(request.getUrl(), request.getGallery());
        revisionService.record(REVISION_ENTITY_TYPE, request.getUrl(), RevisionOperation.UPDATE,
                findFormByUrl(request.getUrl()));
        return request.getUrl();
    }

    public List<ClassShortResponse> getSubclasses() {

        return toShortListItems(classListItemRepository.findAllSubclasses()
                .stream()
                .filter(characterClass -> !characterClass.isHiddenEntity())
                .toList());
    }

    @Transactional(readOnly = true)
    public List<ClassShortResponse> getSubclasses(String parentUrl) {
        CharacterClass characterClass = classRepository.findByUrl(parentUrl)
                .orElseThrow(() -> new EntityNotFoundException("Класс не найден для URL:" + parentUrl));
        var sources = sourceSavedFilterService.getSavedSources();
        if (characterClass.isHiddenEntity()) {
            throw new EntityNotFoundException("Класс не найден для URL:" + parentUrl);
        }

        // Свои подклассы и чужие, привязанные к классу дополнительной связью: подкласс из
        // WoW виден и у класса из PHB, если источник WoW включён
        List<ClassShortResponse> responses = toShortList(Stream.concat(
                        characterClass.getSubclasses().stream(),
                        characterClass.getLinkedSubclasses().stream())
                .distinct()
                // скрытые подклассы (мягкое удаление) в список не попадают — как и в общем списке
                .filter(subclass -> !subclass.isHiddenEntity())
                .filter(subclass -> sources.contains(subclass.getSource().getAcronym()))
                .sorted(Comparator
                        .comparing((CharacterClass c) -> c.getSource().getOfficiality().ordinal())
                        .thenComparing(c -> c.getSource().getCategory().ordinal())
                        .thenComparing(CharacterClass::getName)
                )
                .toList());
        // Ссылка на привязанный подкласс несёт контекст класса, на свой — канонический адрес
        Set<String> ownUrls = characterClass.getSubclasses().stream()
                .map(CharacterClass::getUrl)
                .collect(Collectors.toSet());
        responses.forEach(response -> response.setLinked(!ownUrls.contains(response.getUrl())));
        return responses;
    }

    /**
     * Краткие ответы списка классов или подклассов в исходном порядке.
     *
     * <p>Флаг «есть подклассы» берётся одним запросом на весь список, а не чтением ленивой
     * коллекции у каждой строки: раньше список из восемнадцати классов поднимал почти все
     * подклассы целиком, а список подклассов делал по запросу на строку.</p>
     *
     * @param classes классы или подклассы списка.
     * @return по ответу на каждую запись.
     */
    private List<ClassShortResponse> toShortList(List<CharacterClass> classes) {
        if (classes.isEmpty()) {
            return List.of();
        }

        Set<String> withSubclasses = classRepository.findParentUrlsWithVisibleSubclasses(
                classes.stream().map(CharacterClass::getUrl).toList());

        return classes.stream()
                .map(characterClass -> {
                    ClassShortResponse response = classMapper.toShortListItem(characterClass);
                    response.setHasSubclasses(withSubclasses.contains(characterClass.getUrl()));
                    return response;
                })
                .toList();
    }

    /**
     * То же для записей списка, прочитанных без тяжёлых колонок: поиск разделов «Классы»
     * и «Подклассы» и общий список подклассов.
     *
     * @param classes записи списка.
     * @return по ответу на каждую запись.
     */
    private List<ClassShortResponse> toShortListItems(List<CharacterClassListItem> classes) {
        if (classes.isEmpty()) {
            return List.of();
        }

        Set<String> withSubclasses = classRepository.findParentUrlsWithVisibleSubclasses(
                classes.stream().map(CharacterClassListItem::getUrl).toList());

        return classes.stream()
                .map(characterClass -> {
                    ClassShortResponse response = classMapper.toShortListItem(characterClass);
                    response.setHasSubclasses(withSubclasses.contains(characterClass.getUrl()));
                    return response;
                })
                .toList();
    }

    /**
     * Деталь класса или подкласса.
     *
     * @param url      слаг записи.
     * @param classUrl класс, в контексте которого показан подкласс: основной либо один из
     *                 дополнительных. Из него подставляются недостающие поля и умения
     *                 класса. Пусто — основной класс; класс, которому подкласс недоступен, — 404.
     * @return деталь записи.
     */
    @Transactional(readOnly = true)
    public ClassDetailedResponse findDetailedByUrl(String url, String classUrl) {
        var charClass = findByUrl(url);
        CharacterClass homeParent = charClass.getParent();
        List<ClassShortResponse> availableFor = availableFor(homeParent, charClass.getAdditionalParents());
        contextParent(charClass, classUrl).ifPresent(charClass::setParent);
        var response = classMapper.toDetailedResponse(charClass);
        response.setAvailableFor(availableFor);
        // Маппер смотрит только на собственные подклассы; класс, которому подклассы
        // достались одной дополнительной связью, без этого выглядел бы пустым
        if (homeParent == null && !response.isHasSubclasses()) {
            response.setHasSubclasses(charClass.getLinkedSubclasses().stream()
                    .anyMatch(subclass -> !subclass.isHiddenEntity()));
        }
        fillResponseFieldsFromParentClass(charClass, response);
        resolveFeatureGrantedSpells(response);
        resolveFeatureSpellLists(response);
        optionSourceResolver.resolveForUser(response.getFeatures());
        fillCounterTableColumns(response, parentMechanics(charClass));
        equipmentNameResolver.resolveNames(response.getStartingEquipment());
        response.setGallery(galleryRepository.findAllByUrlAndType(url, SectionType.CLASS)
                .stream()
                .map(Gallery::getImage)
                .toList());
        return response;
    }

    public ClassRequest findFormByUrl(String url) {
        var request = classMapper.toRequest(findByUrl(url));
        request.setGallery(galleryRepository.findAllByUrlAndType(request.getUrl(), SectionType.CLASS)
                .stream()
                .map(Gallery::getImage)
                .toList());
        return request;
    }

    /**
     * Подставляет умениям записи справочника по ссылкам их механики — одним запросом на
     * весь класс.
     *
     * <p>Ссылок в механике достаточно виртуальному столу, но не листу персонажа: чтобы
     * положить заклинание в книгу, ему нужен круг, а чтобы подписать — школа. Ненайденная
     * ссылка просто пропускается: это свободный JSONB, набранный руками в редакторе.</p>
     *
     * @param response деталь класса с уже собранными умениями.
     */
    private void resolveFeatureGrantedSpells(ClassDetailedResponse response) {
        var features = Optional.ofNullable(response.getFeatures()).orElse(List.of());

        var options = features.stream()
                .map(ClassFeatureDto::getOptions)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(Objects::nonNull)
                .toList();

        // Механика самой записи класса идёт наравне с умениями: заклинания, которые даёт
        // взятие класса целиком, листу нужны с кругом так же, как заклинания умения
        var grants = Stream.of(
                        Stream.of(response.getMechanics()),
                        features.stream().map(ClassFeatureDto::getMechanics),
                        options.stream().map(ClassFeatureOptionDto::getMechanics))
                .flatMap(stream -> stream)
                .filter(Objects::nonNull)
                .map(ClassMechanics::getSpells)
                .filter(Objects::nonNull)
                .toList();

        var refs = grants.stream()
                .map(grantedSpellResolver::grantedSpellRefs)
                .flatMap(List::stream)
                .toList();

        // Списки классов, выдаваемые целиком, — тоже одним запросом на весь класс: у
        // друида такой список у каждого умения круга был бы запросом на умение
        var classUrls = grants.stream()
                .map(grantedSpellResolver::classSpellListUrls)
                .flatMap(List::stream)
                .distinct()
                .toList();

        if (refs.isEmpty() && classUrls.isEmpty()) {
            return;
        }

        var spellsByUrl = grantedSpellResolver.shortSpellsByUrl(refs);
        var spellsByClassUrl = grantedSpellResolver.spellsByClassUrl(classUrls);

        var classGranted = grantedSpells(response.getMechanics(), spellsByUrl, spellsByClassUrl);

        if (!classGranted.isEmpty()) {
            response.setGrantedSpells(classGranted);
        }

        for (ClassFeatureDto feature : features) {
            var granted = grantedSpells(feature.getMechanics(), spellsByUrl, spellsByClassUrl);

            if (!granted.isEmpty()) {
                feature.setGrantedSpells(granted);
            }
        }

        // Вариант умения выдаёт заклинания так же, как умение: воззвание колдуна даёт
        // «Огонь фей», и листу персонажа нужен круг заклинания, а не одна ссылка
        for (ClassFeatureOptionDto option : options) {
            var granted = grantedSpells(option.getMechanics(), spellsByUrl, spellsByClassUrl);

            if (!granted.isEmpty()) {
                option.setGrantedSpells(granted);
            }
        }
    }

    /**
     * Подставляет умениям и их вариантам списки расширения заклинаний с данными
     * справочника — одним запросом на весь класс, как и выданные заклинания.
     *
     * <p>Расширение — не выдача: персонаж эти заклинания лишь может подготовить, и лист
     * показывает их в окне добавления. Но круг ему нужен так же — без круга заклинание
     * некуда положить.</p>
     *
     * @param response деталь класса с уже собранными умениями.
     */
    private void resolveFeatureSpellLists(ClassDetailedResponse response) {
        var features = Optional.ofNullable(response.getFeatures()).orElse(List.of());

        var options = features.stream()
                .map(ClassFeatureDto::getOptions)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(Objects::nonNull)
                .toList();

        var refs = Stream.of(
                        Stream.of(response.getMechanics()),
                        features.stream().map(ClassFeatureDto::getMechanics),
                        options.stream().map(ClassFeatureOptionDto::getMechanics))
                .flatMap(stream -> stream)
                .filter(Objects::nonNull)
                .map(ClassMechanics::getSpellList)
                .filter(Objects::nonNull)
                .flatMap(expansion -> grantedSpellResolver.spellListRefs(expansion).stream())
                .toList();

        if (refs.isEmpty()) {
            return;
        }

        var spellsByUrl = grantedSpellResolver.shortSpellsByUrl(refs);

        response.setSpellListGroups(spellListGroups(response.getMechanics(), spellsByUrl));

        for (ClassFeatureDto feature : features) {
            feature.setSpellListGroups(spellListGroups(feature.getMechanics(), spellsByUrl));
        }

        for (ClassFeatureOptionDto option : options) {
            option.setSpellListGroups(spellListGroups(option.getMechanics(), spellsByUrl));
        }
    }

    /**
     * Списки расширения механики записями справочника.
     *
     * @param mechanics   механика умения или его варианта; {@code null} — расширять нечем
     * @param spellsByUrl найденные записи справочника по ссылке
     * @return списки с данными справочника; {@code null} — ссылок нет либо ни одна не найдена
     */
    private Collection<FeatSpellListGroupResponse> spellListGroups(ClassMechanics mechanics,
                                                                    Map<String, SpellShortResponse> spellsByUrl) {
        return mechanics == null ? null : grantedSpellResolver.spellListGroups(mechanics.getSpellList(), spellsByUrl);
    }

    /**
     * Заклинания механики записями справочника.
     *
     * @param mechanics        механика умения или его варианта; {@code null} — выдавать нечего
     * @param spellsByUrl      найденные записи справочника по ссылке
     * @param spellsByClassUrl списки заклинаний по слагу класса
     * @return выданные заклинания; пустой список — выдавать нечего либо ничего не найдено
     */
    private List<GrantedSpellResponse> grantedSpells(ClassMechanics mechanics,
                                                     Map<String, SpellShortResponse> spellsByUrl,
                                                     Map<String, List<SpellShortResponse>> spellsByClassUrl) {
        return grantedSpellResolver.grantedSpells(
                Optional.ofNullable(mechanics).map(ClassMechanics::getSpells).orElse(null),
                spellsByUrl, spellsByClassUrl);
    }

    /**
     * Дописывает в таблицу прогрессии колонки ресурсов, отмеченных «показывать в
     * таблице».
     *
     * <p>Ряд по уровням у такого ресурса уже задан ступенями либо формулой, и второй раз
     * колонкой его не набирают. Колонки выводятся при отдаче, а не хранятся: иначе они
     * разошлись бы с ресурсом при первой же его правке.</p>
     *
     * @param response ответ записи класса.
     */
    /** Дары родительского класса; {@code null} — запись не подкласс либо даров нет. */
    private ClassMechanics parentMechanics(CharacterClass characterClass) {
        CharacterClass parent = characterClass.getParent();
        return parent == null ? null : parent.getMechanics();
    }

    private void fillCounterTableColumns(ClassDetailedResponse response, ClassMechanics parentMechanics) {
        List<CounterTableColumns.Source> sources = new ArrayList<>();
        if (response.getMechanics() != null) {
            sources.add(new CounterTableColumns.Source(response.getMechanics().getCounters(),
                    response.getMechanics().getChoices(), 1));
        }
        // Дары самого класса — тоже источник колонок подкласса: его страница показывает
        // таблицу класса целиком, а «Второе дыхание» задано у класса, не у умения
        if (parentMechanics != null) {
            sources.add(new CounterTableColumns.Source(parentMechanics.getCounters(),
                    parentMechanics.getChoices(), 1));
        }
        for (ClassFeatureDto feature : Optional.ofNullable(response.getFeatures()).orElse(List.of())) {
            if (feature != null && feature.getMechanics() != null) {
                sources.add(new CounterTableColumns.Source(feature.getMechanics().getCounters(),
                        feature.getMechanics().getChoices(), Math.max(1, feature.getLevel())));
            }
        }

        List<ClassTableColumn> table = CounterTableColumns.extend(response.getTable(), sources);
        response.setTable(table.isEmpty() ? response.getTable() : table);
    }

    private void fillResponseFieldsFromParentClass(CharacterClass characterClass, ClassDetailedResponse response) {
        CharacterClass parent = characterClass.getParent();
        if (parent == null) {
            return;
        }

        if (response.getHitDice() == null && parent.getHitDice() != null) {
            response.setHitDice(classMapper.toDiceOptionDto(parent.getHitDice()));
        }

        if (!StringUtils.hasText(response.getPrimaryCharacteristics())) {
            response.setPrimaryCharacteristics(classMapper.toPrimaryCharacteristics(parent));
        }

        if (!StringUtils.hasText(response.getSavingThrows()) && parent.getSavingThrows() != null) {
            response.setSavingThrows(classMapper.toSavingThrowsString(parent.getSavingThrows()));
        }

        if (!StringUtils.hasText(response.getEquipment())) {
            response.setEquipment(parent.getEquipment());
        }

        if (CollectionUtils.isEmpty(response.getStartingEquipment())) {
            response.setStartingEquipment(equipmentMapping.toEquipmentOptionDtos(parent.getStartingEquipment()));
        }

        if (response.getTable() == null) {
            response.setTable(parent.getTable());
        }

        if (response.getProficiency() == null) {
            response.setProficiency(new ClassProficiencyDto());
        }

        if (characterClass.getArmorProficiency() == null
                || CollectionUtils.isEmpty(characterClass.getArmorProficiency().getCategory())) {
            response.getProficiency().setArmor(classMapper.armorProficiencyToString(parent.getArmorProficiency()));
        }
        if (characterClass.getWeaponProficiency() == null
                || characterClass.getWeaponProficiency().hasNoStructuredData()) {
            response.getProficiency().setWeapon(classMapper.weaponProficiencyToString(parent.getWeaponProficiency()));
        }
        if (characterClass.getSkillProficiency() == null
                || CollectionUtils.isEmpty(characterClass.getSkillProficiency().getSkills())) {
            response.getProficiency().setSkill(classMapper.skillProficiencyToString(parent.getSkillProficiency()));
        }
        if (!StringUtils.hasText(characterClass.getToolProficiency())) {
            response.getProficiency().setTool(parent.getToolProficiency());
        }
    }

    /**
     * Дополнительные классы подкласса из запроса.
     *
     * <p>Основной класс среди них не хранится: он и так в {@code parent_url}. Дополнительный
     * класс должен быть классом, а не подклассом, и не самой записью; дополнительные классы
     * бывают только у подкласса.</p>
     *
     * @param request форма класса или подкласса.
     * @return записи дополнительных классов; пустое множество — связей нет.
     */
    private Set<CharacterClass> resolveAdditionalParents(ClassRequest request) {
        Set<String> urls = Optional.ofNullable(request.getAdditionalParentUrls())
                .orElse(Set.of())
                .stream()
                .filter(StringUtils::hasText)
                .filter(classUrl -> !classUrl.equals(request.getParentUrl()))
                .collect(Collectors.toSet());

        if (urls.isEmpty()) {
            return new HashSet<>();
        }
        if (!StringUtils.hasText(request.getParentUrl())) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Дополнительные классы задаются только подклассу: укажите основной класс");
        }

        Set<CharacterClass> parents = new HashSet<>();
        for (String classUrl : urls) {
            if (classUrl.equals(request.getUrl())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Подкласс не может быть дополнительным классом сам себе");
            }
            CharacterClass parent = findByUrl(classUrl);
            if (parent.getParentUrl() != null) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        String.format("Дополнительным классом может быть только класс, а %s — подкласс", classUrl));
            }
            parents.add(parent);
        }
        return parents;
    }

    /**
     * Дополнительный класс, в контексте которого показывается подкласс.
     *
     * <p>Пусто, если контекст не задан или это основной класс. Класс, которому подкласс
     * недоступен (или запись — не подкласс), — 404: адрес сайта
     * {@code /classes/{класс}/{подкласс}} с чужим классом не существует. Прежний адрес
     * класса приводится к текущему.</p>
     *
     * <p>Связь {@code parent} у сущности только для чтения ({@code parent_url} пишет поле
     * {@code parentUrl}), а транзакция чтения ничего не сбрасывает в базу — подмена родителя
     * остаётся в рамках ответа.</p>
     */
    private Optional<CharacterClass> contextParent(CharacterClass characterClass, String classUrl) {
        if (!StringUtils.hasText(classUrl)) {
            return Optional.empty();
        }
        String contextUrl = urlHistory.currentUrl(CLASSES_SECTION, classUrl).orElse(classUrl);
        if (characterClass.getParent() != null && contextUrl.equals(characterClass.getParent().getUrl())) {
            return Optional.empty();
        }
        CharacterClass parent = Optional.ofNullable(characterClass.getAdditionalParents()).orElse(Set.of()).stream()
                .filter(candidate -> contextUrl.equals(candidate.getUrl()))
                .filter(candidate -> !candidate.isHiddenEntity())
                .findFirst()
                .orElseThrow(() -> new EntityNotFoundException(String.format(
                        "Подкласс %s недоступен классу %s", characterClass.getUrl(), classUrl)));
        return Optional.of(parent);
    }

    /**
     * Все классы, которым доступен подкласс: основной первым, затем видимые дополнительные
     * по имени. У класса — пустой список.
     */
    private List<ClassShortResponse> availableFor(CharacterClass homeParent, Collection<CharacterClass> additionalParents) {
        if (homeParent == null) {
            return List.of();
        }
        return Stream.concat(
                        Stream.of(homeParent),
                        Optional.ofNullable(additionalParents).orElse(Set.of()).stream()
                                .filter(parent -> !parent.isHiddenEntity())
                                .sorted(Comparator.comparing(CharacterClass::getName,
                                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))))
                .map(parent -> {
                    // Класс подкласса заведомо с подклассами: флаг не стоит запроса
                    ClassShortResponse response = classMapper.toShortListItem(parent);
                    response.setHasSubclasses(true);
                    return response;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public ClassDetailedResponse preview(ClassRequest request) {
        CharacterClass parent = Optional.ofNullable(request.getParentUrl())
                .map(this::findByUrl)
                .orElse(null);
        Source source = Optional.ofNullable(request.getSource())
                .map(SourceRequest::getUrl)
                .map(sourceService::findByUrl)
                .orElse(null);
        var entity = classMapper.toEntity(request, source);
        entity.setParent(parent);
        entity.setAdditionalParents(resolveAdditionalParents(request));
        var response = classMapper.toDetailedResponse(entity);
        response.setAvailableFor(availableFor(parent, entity.getAdditionalParents()));
        // Предпросмотр показывает то же, что и сохранённая запись: заклинания умений с
        // кругом и школой, а не одни ссылки
        resolveFeatureGrantedSpells(response);
        resolveFeatureSpellLists(response);
        optionSourceResolver.resolve(response.getFeatures());
        fillCounterTableColumns(response, parentMechanics(entity));
        equipmentNameResolver.resolveNames(response.getStartingEquipment());
        response.setGallery(galleryRepository.findAllByUrlAndType(response.getUrl(), SectionType.CLASS)
                .stream()
                .map(Gallery::getImage)
                .toList());
        return response;
    }

    @Transactional(readOnly = true)
    public Set<CharacterClass> findAllById(Set<String> urls)
    {
        if (urls == null || urls.isEmpty())
        {
            return Set.of();
        }
        return urls.stream()
                .map(classRepository::getReferenceById)
                .collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public List<CharacterClass> findAllMagicSubclasses() {
        return classRepository.findAllSubclassesWithSpellAffiliationAndCasterTypeNot(CasterType.NONE);
    }

    private Source getSource(SourceRequest source) {
        return Optional.ofNullable(source)
                .map(SourceRequest::getUrl)
                .map(sourceService::findByUrl)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<CharacterClass> findAllMagicClasses() {
        return classRepository.findAllByParentIsNullAndCasterTypeNot(CasterType.NONE);
    }

    private void saveGallery(String url, List<String> gallery) {
        if (!CollectionUtils.isEmpty(gallery)) {
            gallery.forEach(
                    image -> galleryRepository.save(Gallery.builder()
                            .url(url)
                            .type(SectionType.CLASS)
                            .image(image)
                            .build()));
        }
    }

    public List<ClassAbilityImprovementResponse> getAbilityImprovements() {
        return classRepository.findAllByParentIsNull(Sort.by("name")).stream()
                .map(classMapper::toAbilityResponse)
                .toList();
    }
}
