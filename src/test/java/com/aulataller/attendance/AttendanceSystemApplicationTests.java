package com.aulataller.attendance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Levanta el contexto completo (Flyway + validación del esquema), así que necesita PostgreSQL.
 * Solo corre si están definidas las variables PG* (PGHOST, PGPORT, PGDATABASE, PGUSER,
 * PGPASSWORD); sin ellas se omite para que {@code ./mvnw test} pase sin base de datos.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "PGHOST", matches = ".+")
class AttendanceSystemApplicationTests {

	@Test
	void contextLoads() {
	}

}
