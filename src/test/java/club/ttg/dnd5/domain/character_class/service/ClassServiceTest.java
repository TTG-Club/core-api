package club.ttg.dnd5.domain.character_class.service;

import club.ttg.dnd5.domain.common.service.GrantedSpellResolver;
import club.ttg.dnd5.domain.character_class.model.CharacterClass;
import club.ttg.dnd5.domain.character_class.repository.ClassListItemRepository;
import club.ttg.dnd5.domain.character_class.repository.ClassRepository;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassDetailedResponse;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassRequest;
import club.ttg.dnd5.domain.character_class.rest.dto.ClassShortResponse;
import club.ttg.dnd5.domain.character_class.rest.mapper.ClassMapper;
import club.ttg.dnd5.domain.common.repository.GalleryRepository;
import club.ttg.dnd5.domain.common.rest.mapper.EquipmentMapping;
import club.ttg.dnd5.domain.common.url.EntityUrlHistoryRegistry;
import club.ttg.dnd5.domain.common.version.EntityVersionService;
import club.ttg.dnd5.domain.item.service.EquipmentNameResolver;
import club.ttg.dnd5.domain.revision.service.EntityRevisionService;
import club.ttg.dnd5.domain.source.service.SourceSavedFilterService;
import club.ttg.dnd5.domain.source.model.Source;
import club.ttg.dnd5.domain.source.model.SourceCategory;
import club.ttg.dnd5.domain.source.model.SourceOfficiality;
import club.ttg.dnd5.domain.source.service.SourceService;
import club.ttg.dnd5.exception.ApiException;
import club.ttg.dnd5.exception.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ClassServiceTest {
    private final ClassRepository classRepository = mock(ClassRepository.class);
    private final ClassMapper classMapper = mock(ClassMapper.class);
    private final ClassQueryDslSearchService classQueryDslSearchService = mock(ClassQueryDslSearchService.class);
    private final SourceService sourceService = mock(SourceService.class);
    private final GalleryRepository galleryRepository = mock(GalleryRepository.class);
    private final SourceSavedFilterService sourceSavedFilterService = mock(SourceSavedFilterService.class);
    private final EntityRevisionService revisionService = mock(EntityRevisionService.class);
    private final EquipmentNameResolver equipmentNameResolver = mock(EquipmentNameResolver.class);
    private final EquipmentMapping equipmentMapping = mock(EquipmentMapping.class);
    private final GrantedSpellResolver grantedSpellResolver = mock(GrantedSpellResolver.class);
    private final EntityUrlHistoryRegistry urlHistory = mock(EntityUrlHistoryRegistry.class);
    private final ClassService service = new ClassService(
            classRepository,
            classMapper,
            classQueryDslSearchService,
            sourceService,
            galleryRepository,
            sourceSavedFilterService,
            revisionService,
            equipmentNameResolver,
            equipmentMapping,
            grantedSpellResolver,
            mock(ClassListItemRepository.class),
            urlHistory,
            mock(EntityVersionService.class),
            mock(ClassFeatureOptionSourceResolver.class)
    );

    @Test
    void updateRenamedRootClassDoesNotLookupNullParent() {
        CharacterClass existingClass = new CharacterClass();
        existingClass.setUrl("old-url");

        CharacterClass mappedClass = new CharacterClass();
        mappedClass.setUrl("new-url");

        ClassRequest request = new ClassRequest();
        request.setUrl("new-url");

        when(classRepository.findById("old-url")).thenReturn(Optional.of(existingClass));
        when(classMapper.toEntity(request, null)).thenReturn(mappedClass);
        // Снимок версии после переименования читает сущность по новому url.
        when(classRepository.findById("new-url")).thenReturn(Optional.of(mappedClass));
        when(classMapper.toRequest(mappedClass)).thenReturn(new ClassRequest());

        service.update("old-url", request);

        ArgumentCaptor<CharacterClass> captor = ArgumentCaptor.forClass(CharacterClass.class);
        verify(classRepository).save(captor.capture());
        verify(classRepository, never()).getReferenceById(any());
        assertNull(captor.getValue().getParent());
    }

    /** Подклассы класса — свои и привязанные дополнительной связью, без скрытых и повторов. */
    @Test
    void subclassesOfClassIncludeLinkedOnes() {
        CharacterClass paladin = named("paladin", "Паладин", null);
        CharacterClass devotion = named("oath-of-devotion", "Клятва преданности", "PHB");
        CharacterClass silverHand = named("silver-hand", "Серебряная длань", "WOW");
        CharacterClass hidden = named("hidden-order", "Скрытый орден", "WOW");
        hidden.setHiddenEntity(true);
        CharacterClass ownAndLinked = named("twice", "Дважды", "PHB");
        paladin.setSubclasses(List.of(devotion, ownAndLinked));
        paladin.setLinkedSubclasses(Set.of(silverHand, hidden, ownAndLinked));

        when(classRepository.findByUrl("paladin")).thenReturn(Optional.of(paladin));
        when(sourceSavedFilterService.getSavedSources()).thenReturn(Set.of("PHB", "WOW"));
        when(classMapper.toShortListItem(any(CharacterClass.class))).thenAnswer(invocation -> {
            ClassShortResponse response = new ClassShortResponse();
            response.setUrl(invocation.<CharacterClass>getArgument(0).getUrl());
            return response;
        });

        List<ClassShortResponse> subclasses = service.getSubclasses("paladin");

        assertEquals(List.of("twice", "oath-of-devotion", "silver-hand"),
                subclasses.stream().map(ClassShortResponse::getUrl).toList());
        // Свой подкласс, даже привязанный повторно, — свой: ссылка на него каноническая
        assertEquals(List.of(false, false, true),
                subclasses.stream().map(ClassShortResponse::isLinked).toList());
    }

    /** Подкласс выключенного источника не показывается и у класса, к которому привязан. */
    @Test
    void linkedSubclassOfDisabledSourceIsHidden() {
        CharacterClass paladin = named("paladin", "Паладин", null);
        paladin.setSubclasses(List.of());
        paladin.setLinkedSubclasses(Set.of(named("silver-hand", "Серебряная длань", "WOW")));

        when(classRepository.findByUrl("paladin")).thenReturn(Optional.of(paladin));
        when(sourceSavedFilterService.getSavedSources()).thenReturn(Set.of("PHB"));

        assertTrue(service.getSubclasses("paladin").isEmpty());
    }

    @Test
    void additionalParentsRequireMainParent() {
        ClassRequest request = new ClassRequest();
        request.setUrl("paladin-wow");
        request.setAdditionalParentUrls(Set.of("paladin"));

        assertThrows(ApiException.class, () -> service.save(request));
        verify(classRepository, never()).save(any());
    }

    @Test
    void additionalParentMustBeClassNotSubclass() {
        CharacterClass devotion = named("oath-of-devotion", "Клятва преданности", "PHB");
        devotion.setParentUrl("paladin");
        when(classRepository.findById("oath-of-devotion")).thenReturn(Optional.of(devotion));

        ClassRequest request = new ClassRequest();
        request.setUrl("silver-hand");
        request.setParentUrl("paladin-wow");
        request.setAdditionalParentUrls(Set.of("oath-of-devotion"));

        assertThrows(ApiException.class, () -> service.save(request));
        verify(classRepository, never()).save(any());
    }

    /** Основной класс среди дополнительных не хранится: он уже в parent_url. */
    @Test
    void mainParentIsNotStoredAsAdditional() {
        CharacterClass paladinWow = named("paladin-wow", "Паладин (WoW)", "WOW");
        CharacterClass paladin = named("paladin", "Паладин", "PHB");
        CharacterClass mapped = named("silver-hand", "Серебряная длань", "WOW");
        when(classRepository.findById("paladin-wow")).thenReturn(Optional.of(paladinWow));
        when(classRepository.findById("paladin")).thenReturn(Optional.of(paladin));

        ClassRequest request = new ClassRequest();
        request.setUrl("silver-hand");
        request.setParentUrl("paladin-wow");
        request.setAdditionalParentUrls(Set.of("paladin-wow", "paladin"));
        when(classMapper.toEntity(request, null)).thenReturn(mapped);
        when(classRepository.save(mapped)).thenReturn(mapped);
        when(classRepository.findById("silver-hand")).thenReturn(Optional.of(mapped));
        when(classRepository.existsById("silver-hand")).thenReturn(false);
        when(classMapper.toRequest(mapped)).thenReturn(new ClassRequest());
        when(classMapper.toDetailedResponse(mapped)).thenReturn(new ClassDetailedResponse());
        when(classMapper.toShortListItem(any(CharacterClass.class))).thenReturn(new ClassShortResponse());

        service.save(request);

        assertEquals(Set.of(paladin), mapped.getAdditionalParents());
    }

    /**
     * Подкласс в контексте дополнительного класса: родителем ответа становится он, в
     * основном — основной, по прежнему адресу класса — текущий, в чужом — 404. Список
     * классов подкласса — основной первым.
     */
    @Test
    void detailUsesRequestedAdditionalClassAsContext() {
        CharacterClass paladinWow = named("paladin-wow", "Паладин (WoW)", "WOW");
        CharacterClass paladin = named("paladin", "Паладин", "PHB");
        CharacterClass silverHand = named("silver-hand", "Серебряная длань", "WOW");
        silverHand.setParentUrl("paladin-wow");
        silverHand.setParent(paladinWow);
        silverHand.setAdditionalParents(new HashSet<>(Set.of(paladin)));
        when(classRepository.findById("silver-hand")).thenReturn(Optional.of(silverHand));
        when(classMapper.toShortListItem(any(CharacterClass.class))).thenAnswer(invocation -> {
            ClassShortResponse response = new ClassShortResponse();
            response.setUrl(invocation.<CharacterClass>getArgument(0).getUrl());
            return response;
        });
        List<String> mappedParents = new ArrayList<>();
        when(classMapper.toDetailedResponse(silverHand)).thenAnswer(invocation -> {
            mappedParents.add(invocation.<CharacterClass>getArgument(0).getParent().getUrl());
            return new ClassDetailedResponse();
        });

        ClassDetailedResponse response = service.findDetailedByUrl("silver-hand", "paladin");
        silverHand.setParent(paladinWow);
        service.findDetailedByUrl("silver-hand", "paladin-wow");
        silverHand.setParent(paladinWow);
        when(urlHistory.currentUrl("classes", "paladin-old")).thenReturn(Optional.of("paladin"));
        service.findDetailedByUrl("silver-hand", "paladin-old");

        assertThrows(EntityNotFoundException.class, () -> service.findDetailedByUrl("silver-hand", "druid"));
        assertEquals(List.of("paladin", "paladin-wow", "paladin"), mappedParents);
        assertEquals(List.of("paladin-wow", "paladin"),
                response.getAvailableFor().stream().map(ClassShortResponse::getUrl).toList());
    }

    /** Отвязанный класс помечается изменённым — иначе выгрузка VTTG оставила бы в нём подкласс. */
    @Test
    void updateTouchesClassThatLostSubclass() {
        CharacterClass paladin = named("paladin", "Паладин", "PHB");
        CharacterClass silverHand = named("silver-hand", "Серебряная длань", "WOW");
        silverHand.setParentUrl("paladin-wow");
        silverHand.setAdditionalParents(new HashSet<>(Set.of(paladin)));
        when(classRepository.findById("silver-hand")).thenReturn(Optional.of(silverHand));
        when(classMapper.toRequest(silverHand)).thenReturn(new ClassRequest());

        ClassRequest request = new ClassRequest();
        request.setUrl("silver-hand");
        request.setParentUrl("paladin-wow");

        service.update("silver-hand", request);

        assertTrue(silverHand.getAdditionalParents().isEmpty());
        assertNotNull(silverHand.getUpdatedAt());
        assertNotNull(paladin.getUpdatedAt());
    }

    private CharacterClass named(String url, String name, String acronym) {
        CharacterClass characterClass = new CharacterClass();
        characterClass.setUrl(url);
        characterClass.setName(name);
        Source source = new Source();
        source.setAcronym(acronym);
        source.setOfficiality(SourceOfficiality.OFFICIAL);
        source.setCategory(SourceCategory.CORE);
        characterClass.setSource(source);
        return characterClass;
    }
}
