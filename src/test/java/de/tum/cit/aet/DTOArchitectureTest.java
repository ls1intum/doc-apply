package de.tum.cit.aet;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import jakarta.persistence.Entity;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;

/**
 * Architecture tests verifying proper DTO usage and entity encapsulation.
 *
 * These tests ensure that:
 * - REST controllers do not return @Entity types directly (should return DTOs instead)
 * - REST controllers do not accept @Entity types in @RequestBody/@RequestPart parameters
 * - DTO classes do not contain fields that reference @Entity types
 * - REST endpoints declare who may call them
 * - records that create or update something carry no state or owner
 */
class DTOArchitectureTest {

    private static final String BASE_PACKAGE = "de.tum.cit.aet";

    private static JavaClasses productionClasses;

    @BeforeAll
    static void loadClasses() {
        productionClasses = new ClassFileImporter().withImportOption(new ImportOption.DoNotIncludeTests()).importPackages(BASE_PACKAGE);
    }

    /**
     * Verifies that every endpoint says who may call it, with an access annotation on the method or its controller.
     * Endpoints for everybody carry the public annotation, so a missing annotation is always a mistake.
     */
    @Test
    void restEndpointsShouldDeclareWhoMayCallThem() {
        List<String> violations = productionClasses
            .stream()
            .filter(controller -> controller.isAnnotatedWith(RestController.class))
            .map(JavaClass::reflect)
            .filter(controller -> !AnnotatedElementUtils.hasAnnotation(controller, PreAuthorize.class))
            .flatMap(controller -> Arrays.stream(controller.getDeclaredMethods()))
            .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
            .filter(method -> !AnnotatedElementUtils.hasAnnotation(method, PreAuthorize.class))
            .map(method -> method.getDeclaringClass().getSimpleName() + "#" + method.getName())
            .toList();

        assertThat(violations).isEmpty();
    }

    /**
     * Verifies that records which create or update something do not accept the state or the owner of the entity. The
     * server decides about both, so a caller must not be able to send them.
     */
    @Test
    void updateRecordsShouldNotCarryStateOrOwner() {
        Set<String> ownerFields = Set.of("createdBy", "owner", "ownerId", "userId", "applicantId");

        List<String> violations = productionClasses
            .stream()
            .filter(dto -> dto.isRecord() && dto.getSimpleName().matches("(Update|Create)[A-Z].*DTO|.*(Update|Creation)DTO"))
            .map(JavaClass::reflect)
            .flatMap(dto -> Arrays.stream(dto.getRecordComponents()))
            .filter(field -> field.getType().getSimpleName().matches(".*(State|Status)") || ownerFields.contains(field.getName()))
            .map(field -> field.getDeclaringRecord().getSimpleName() + "#" + field.getName())
            .toList();

        assertThat(violations).isEmpty();
    }

    /**
     * Verifies that REST controllers do not return @Entity types directly.
     * Controllers should always return DTOs to avoid exposing internal persistence models.
     */
    @Test
    void restControllersShouldNotReturnEntities() {
        List<String> violations = new ArrayList<>();

        ArchCondition<JavaClass> condition = new ArchCondition<JavaClass>("not return @Entity types from REST controller methods") {
            @Override
            public void check(JavaClass controllerClass, ConditionEvents events) {
                Class<?> reflectedController = controllerClass.reflect();

                for (JavaMethod archMethod : controllerClass.getMethods()) {
                    if (!archMethod.getOwner().equals(controllerClass)) {
                        continue;
                    }

                    Method reflectedMethod = findMatchingDeclaredMethod(reflectedController, archMethod);
                    if (reflectedMethod == null) {
                        continue;
                    }

                    Type returnType = reflectedMethod.getGenericReturnType();
                    Optional<Class<?>> entityType = findFirstEntityType(returnType);

                    if (entityType.isEmpty()) {
                        entityType = findFirstEntityType(reflectedMethod.getAnnotatedReturnType().getType());
                    }

                    entityType.ifPresent(entity ->
                        violations.add(
                            String.format(
                                "%s#%s returns entity '%s' (return type: %s)",
                                controllerClass.getSimpleName(),
                                archMethod.getName(),
                                entity.getSimpleName(),
                                returnType.getTypeName()
                            )
                        )
                    );
                }
            }
        };

        classes()
            .that()
            .resideInAPackage(BASE_PACKAGE + "..")
            .and()
            .areAnnotatedWith(RestController.class)
            .should(condition)
            .allowEmptyShould(true)
            .check(productionClasses);

        assertThat(violations)
            .as(
                "REST controllers must not return @Entity types directly. Use DTOs instead.\nViolations:\n%s",
                String.join("\n", violations)
            )
            .isEmpty();
    }

    /**
     * Verifies that REST controllers do not accept @Entity types in @RequestBody or @RequestPart parameters.
     * Controllers should accept DTOs instead of entities as input.
     */
    @Test
    void restControllersShouldNotAcceptEntitiesAsInput() {
        List<String> violations = new ArrayList<>();

        ArchCondition<JavaClass> condition = new ArchCondition<JavaClass>("not use @Entity types in @RequestBody/@RequestPart parameters") {
            @Override
            public void check(JavaClass controllerClass, ConditionEvents events) {
                Class<?> reflectedController = controllerClass.reflect();

                for (JavaMethod archMethod : controllerClass.getMethods()) {
                    if (!archMethod.getOwner().equals(controllerClass)) {
                        continue;
                    }

                    Method reflectedMethod = findMatchingDeclaredMethod(reflectedController, archMethod);
                    if (reflectedMethod == null) {
                        continue;
                    }

                    Parameter[] parameters = reflectedMethod.getParameters();
                    AnnotatedType[] annotatedParameterTypes = reflectedMethod.getAnnotatedParameterTypes();

                    for (int i = 0; i < parameters.length; i++) {
                        Parameter parameter = parameters[i];

                        if (!parameter.isAnnotationPresent(RequestBody.class) && !parameter.isAnnotationPresent(RequestPart.class)) {
                            continue;
                        }

                        Type parameterType = parameter.getParameterizedType();
                        Optional<Class<?>> entityType = findFirstEntityType(parameterType);

                        if (entityType.isEmpty()) {
                            entityType = findFirstEntityType(annotatedParameterTypes[i].getType());
                        }

                        String annotation = parameter.isAnnotationPresent(RequestBody.class) ? "@RequestBody" : "@RequestPart";
                        entityType.ifPresent(entity ->
                            violations.add(
                                String.format(
                                    "%s#%s accepts entity '%s' via %s (parameter type: %s)",
                                    controllerClass.getSimpleName(),
                                    archMethod.getName(),
                                    entity.getSimpleName(),
                                    annotation,
                                    parameterType.getTypeName()
                                )
                            )
                        );
                    }
                }
            }
        };

        classes()
            .that()
            .resideInAPackage(BASE_PACKAGE + "..")
            .and()
            .areAnnotatedWith(RestController.class)
            .should(condition)
            .allowEmptyShould(true)
            .check(productionClasses);

        assertThat(violations)
            .as(
                "REST controllers must not accept @Entity types in @RequestBody/@RequestPart. Use DTOs instead.\nViolations:\n%s",
                String.join("\n", violations)
            )
            .isEmpty();
    }

    /**
     * Verifies that DTO classes do not contain fields that reference @Entity types.
     *
     * This prevents the "lazy wrapper" anti-pattern where DTOs simply wrap entity objects.
     * DTOs should only contain primitive types, date/time types, enums, and other DTOs.
     */
    @Test
    void dtosShouldNotContainEntityFields() {
        List<String> violations = new ArrayList<>();

        ArchCondition<JavaClass> condition = new ArchCondition<JavaClass>("not contain fields that reference @Entity types") {
            @Override
            public void check(JavaClass dtoClass, ConditionEvents events) {
                Class<?> reflectedDto = dtoClass.reflect();

                for (Field field : reflectedDto.getDeclaredFields()) {
                    if (field.isSynthetic()) {
                        continue;
                    }

                    Type fieldType = field.getGenericType();
                    Optional<Class<?>> entityType = findFirstEntityType(fieldType);

                    entityType.ifPresent(entity ->
                        violations.add(
                            String.format(
                                "%s.%s references entity '%s' (field type: %s)",
                                dtoClass.getSimpleName(),
                                field.getName(),
                                entity.getSimpleName(),
                                fieldType.getTypeName()
                            )
                        )
                    );
                }
            }
        };

        classes()
            .that()
            .resideInAPackage(BASE_PACKAGE + "..")
            .and()
            .haveSimpleNameEndingWith("DTO")
            .should(condition)
            .allowEmptyShould(true)
            .check(productionClasses);

        assertThat(violations)
            .as(
                "DTOs must not contain @Entity fields. Use primitive types, enums, or other DTOs instead.\nViolations:\n%s",
                String.join("\n", violations)
            )
            .isEmpty();
    }

    /**
     * Matches an ArchUnit JavaMethod to the corresponding reflective Method on the controller class.
     */
    private static Method findMatchingDeclaredMethod(Class<?> owner, JavaMethod archMethod) {
        String name = archMethod.getName();
        Class<?>[] rawParamTypes = archMethod.getRawParameterTypes().stream().map(JavaClass::reflect).toArray(Class<?>[]::new);

        try {
            return owner.getDeclaredMethod(name, rawParamTypes);
        } catch (NoSuchMethodException ex) {
            for (Method method : owner.getDeclaredMethods()) {
                if (!method.getName().equals(name) || method.getParameterCount() != rawParamTypes.length) {
                    continue;
                }
                Class<?>[] actual = method.getParameterTypes();
                boolean same = true;
                for (int i = 0; i < actual.length; i++) {
                    if (!actual[i].equals(rawParamTypes[i])) {
                        same = false;
                        break;
                    }
                }
                if (same) {
                    return method;
                }
            }
            return null;
        }
    }

    /**
     * Recursively inspects a Java reflection Type to find the first @Entity class.
     * Handles nested generics, arrays, generic arrays, and wildcards.
     */
    private static Optional<Class<?>> findFirstEntityType(Type type) {
        return switch (type) {
            case Class<?> cls -> {
                if (cls.isAnnotationPresent(Entity.class)) {
                    yield Optional.of(cls);
                }
                if (cls.isArray()) {
                    yield findFirstEntityType(cls.getComponentType());
                }
                yield Optional.empty();
            }
            case ParameterizedType pt -> {
                for (Type arg : pt.getActualTypeArguments()) {
                    Optional<Class<?>> found = findFirstEntityType(arg);
                    if (found.isPresent()) {
                        yield found;
                    }
                }
                yield findFirstEntityType(pt.getRawType());
            }
            case GenericArrayType gat -> findFirstEntityType(gat.getGenericComponentType());
            case WildcardType wt -> {
                for (Type upper : wt.getUpperBounds()) {
                    Optional<Class<?>> found = findFirstEntityType(upper);
                    if (found.isPresent()) {
                        yield found;
                    }
                }
                for (Type lower : wt.getLowerBounds()) {
                    Optional<Class<?>> found = findFirstEntityType(lower);
                    if (found.isPresent()) {
                        yield found;
                    }
                }
                yield Optional.empty();
            }
            default -> Optional.empty();
        };
    }
}
