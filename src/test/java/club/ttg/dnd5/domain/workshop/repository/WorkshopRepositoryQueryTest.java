package club.ttg.dnd5.domain.workshop.repository;

import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.MappedSuperclass;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.hibernate.engine.jdbc.connections.internal.UserSuppliedConnectionProviderImpl;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.data.jpa.repository.Query;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

/**
 * Разбирает запрос счётчиков мастерской настоящим Hibernate, но без базы: соединение
 * подменено, проверяется итоговый SQL.
 */
class WorkshopRepositoryQueryTest {

    @Test
    void countsVisibleEntriesOfEveryWorkshopSection() throws Exception {
        String sql = renderSql(WorkshopRepository.class
                .getMethod("findWorkshopUserSections", String.class)
                .getAnnotation(Query.class)
                .value());

        assertThat(sql).contains(
                "from background ", "from bestiary ", "from feat ", "from glossary ",
                "from bastion_facility ", "from magic_item ", "from species ", "from item ",
                "from spell ", "from class ", "from source ");
        // Пометка «скрыта» есть у всех разделов, кроме источников.
        assertThat(sql.split("is_hidden_entity", -1)).hasSize(11);
    }

    private static String renderSql(String hql) {
        List<String> statements = new ArrayList<>();
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect")
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .applySetting("hibernate.physical_naming_strategy",
                        "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy")
                .addService(ConnectionProvider.class, new UserSuppliedConnectionProviderImpl())
                .build();

        try (SessionFactory sessionFactory = entities(registry).buildMetadata().buildSessionFactory();
             var session = sessionFactory.withOptions()
                     .connection(mock(Connection.class, RETURNS_DEEP_STUBS))
                     .statementInspector(sql -> {
                         statements.add(sql);
                         return sql;
                     })
                     .openSession()) {
            session.createQuery(hql, Object[].class).setParameter("username", "author").list();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }

        assertThat(statements).hasSize(1);
        return statements.getFirst().toLowerCase();
    }

    private static MetadataSources entities(StandardServiceRegistry registry) {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Embeddable.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(MappedSuperclass.class));

        MetadataSources sources = new MetadataSources(registry);
        scanner.findCandidateComponents("club.ttg.dnd5")
                .forEach(candidate -> sources.addAnnotatedClassName(candidate.getBeanClassName()));
        return sources;
    }
}
