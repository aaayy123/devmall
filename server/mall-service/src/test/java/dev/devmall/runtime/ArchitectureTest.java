package dev.devmall.runtime;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
    private static final Path SRC=Path.of("src/main/java/dev/devmall/runtime");

    @Test void controllersCallServicesNotPersistence() throws Exception {
        try(var paths=Files.list(SRC.resolve("controller"))) {
            var java=paths.filter(p->p.toString().endsWith(".java")).toList();
            assertTrue(java.size()>=4);
            for(var path:java) {
                var source=Files.readString(path);
                assertFalse(source.contains("runtime.mapper.") || source.contains("runtime.service.impl.") || source.contains("DomainDatabase")
                    || source.contains("JdbcTemplate") || source.contains("SqlSession"),path.toString());
            }
        }
    }

    @Test void servicesExposeInterfacesAndUseSpringImplementations() throws Exception {
        var dir=SRC.resolve("service");
        try(var paths=Files.list(dir)) {
            var interfaces=paths.filter(p->p.toString().endsWith(".java")).toList();
            assertTrue(interfaces.size()>=12,"Application service contracts are missing");
            for(var path:interfaces){
                String name=path.getFileName().toString().replace(".java","");
                var contract=Class.forName("dev.devmall.runtime.service."+name,false,getClass().getClassLoader());
                var implementation=Class.forName("dev.devmall.runtime.service.impl."+name+"Impl",false,getClass().getClassLoader());
                assertTrue(contract.isInterface(),name);
                assertTrue(contract.isAssignableFrom(implementation),name);
                assertTrue(implementation.isAnnotationPresent(Service.class),name);
                var source=Files.readString(path);
                assertFalse(source.contains("runtime.mapper.")||source.contains("TransactionTemplate")
                    ||source.contains("runtime.service.impl."),name);
                for(var method:contract.getDeclaredMethods()){
                    assertFalse(method.isDefault(),method.toString());
                    assertEquals(implementation,implementation.getMethod(method.getName(),method.getParameterTypes()).getDeclaringClass());
                }
                for(var method:implementation.getDeclaredMethods()){
                    if(method.isAnnotationPresent(Scheduled.class)){
                        assertTrue(Set.of("poll","recover").contains(method.getName()));
                        assertThrows(NoSuchMethodException.class,()->contract.getMethod(method.getName(),method.getParameterTypes()));
                    }
                }
            }
        }
    }

    @Test void serviceContainsNoSqlAndPersistenceDoesNotImportHttp() throws Exception {
        assertFalse(Files.exists(SRC.resolve("dao")), "Business persistence belongs in mapper, not a fourth layer");
        for(var layer:new String[]{"service","mapper"}) {
            try(var paths=Files.walk(SRC.resolve(layer))) {
                for(var path:paths.filter(p->p.toString().endsWith(".java")).toList()) {
                    var source=Files.readString(path);
                    assertFalse(source.contains("runtime.controller.") || source.contains("runtime.dao.")
                        || source.contains("JdbcTemplate") || source.contains("SqlSession")
                        || source.matches("(?is).*\\b(?:SELECT\\s+.+?\\s+FROM|INSERT\\s+INTO|UPDATE\\s+\\w+\\s+SET|DELETE\\s+FROM)\\b.*"),
                        path.toString());
                    if(layer.equals("mapper")) {
                        assertTrue(source.contains("@Mapper") && source.contains("public interface"),path.toString());
                        for(var annotation:new String[]{"@Select","@Insert","@Update","@Delete"}) {
                            assertFalse(source.contains(annotation), path.toString());
                        }
                    }
                }
            }
        }
    }
}
