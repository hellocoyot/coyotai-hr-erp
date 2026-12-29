package ai.coyot.hr.tenancy.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

class ModulePathsTest {

    /** Guards every future screen: a server path that is not in the list fails the build. */
    @Test
    void everyServerPathIsInTheList() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        var paths = new TreeSet<String>();
        for (var bean : scanner.findCandidateComponents("ai.coyot.hr")) {
            var type = Class.forName(bean.getBeanClassName());
            var base = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            var prefix = base == null || base.path().length == 0 ? "" : base.path()[0];
            for (var method : type.getDeclaredMethods()) {
                var mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping != null) {
                    paths.add(prefix + (mapping.path().length == 0 ? "" : mapping.path()[0]));
                }
            }
        }
        assertThat(paths).hasSizeGreaterThan(100);
        assertThat(paths.stream().filter(p -> ModulePaths.needOf(p).isEmpty())).isEmpty();
    }

    @Test
    void theLongestLineDecides() {
        assertThat(met("/api/v1/employees/{id}/job")).isTrue();
        assertThat(met("/api/v1/employees/{employeeId}/shifts")).isFalse();
        assertThat(met("/api/v1/employees/{employeeId}/shifts", "attendance")).isTrue();
        assertThat(met("/api/v1/policies/{id}/file", "policies")).isTrue();
        assertThat(met("/api/v1/policies/mine", "policies")).isFalse();
        assertThat(met("/api/v1/policies/mine", "policies", "self_service")).isTrue();
        // Somebody asked for extra work must be able to answer, also in a company without self-service.
        assertThat(met("/api/v1/me/attendance", "attendance")).isFalse();
        assertThat(met("/api/v1/me/attendance/extra-work", "attendance")).isTrue();
        assertThat(met("/api/v1/me/time", "leave", "self_service")).isTrue();
        assertThat(met("/api/v1/me/time", "leave", "attendance")).isFalse();
        assertThat(ModulePaths.needOf("/api/v1/letters-new")).isEmpty(); // only whole parts of a path match
    }

    private static boolean met(String pattern, String... on) {
        return ModulePaths.needOf(pattern).orElseThrow().metBy(Set.of(on));
    }
}
