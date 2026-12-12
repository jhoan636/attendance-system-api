# Attendance System API · Aula Taller

API REST para el control de asistencia de Aula Taller: registra la asistencia de los estudiantes a cursos de acompañamiento y servicios, organizada por sede y programa académico. Está en producción y alimenta el frontend en React ([attendance-system-web](https://github.com/jhoan636/attendance-system-web)).

## Stack

- Java 17 (el código) · Java 21 (la imagen de producción) · Spring Boot 4
- Spring Web MVC · Spring Data JPA · Bean Validation
- PostgreSQL · Flyway para versionar el esquema
- springdoc-openapi (Swagger UI, apagado por defecto)
- Lombok · Maven
- Despliegue en Railway con el `Dockerfile` de la raíz

## Dominio

| Recurso | Qué representa |
| --- | --- |
| `User` | Personas del sistema, identificadas por documento |
| `Campus` | Sedes |
| `AcademicProgram` | Programas académicos |
| `AccompanimentCourse` | Cursos de acompañamiento |
| `ServiceType` | Tipos de servicio que generan asistencia |
| `Attendance` | Registro de asistencia (con `createdAt` en UTC) |
| `RoleAccessCode` | Códigos de acceso por rol |

## Endpoints

Base `/api`. No hay autenticación: es un kiosko.

| Endpoint | Respuesta |
| --- | --- |
| `GET /api/health` | `200 {"status":"UP"}`. No toca la base de datos |
| `GET /api/users/find/{nationalId}` | `UserResponse` · `404` si no existe |
| `POST /api/users` | `201 UserResponse` · `400` validación · `409` documento o correo duplicado |
| `POST /api/attendance` | `201 AttendanceResponse` · `404` usuario, servicio o asignatura inexistente |
| `GET /api/campuses`, `/academic-programs`, `/service-types`, `/accompaniment-courses` | `[{ id, name }]`, con `Cache-Control: public, max-age=300` |

Todos los errores tienen la misma forma (`ApiError`):

```json
{ "timestamp": "...", "status": 400, "error": "Bad Request", "message": "La validación falló", "path": "/api/users", "fieldErrors": { "nationalId": "..." } }
```

Códigos usados: `400` datos inválidos o JSON ilegible, `404` recurso o ruta inexistente, `405`, `409` duplicado, `413` cuerpo de más de 16 KB, `415`, `429` demasiadas peticiones (con `Retry-After`) y `500` con un mensaje fijo (el detalle queda en el log del servidor).

El código que se le muestra a la persona al registrar una asistencia es `sessionCode` de `AttendanceResponse` (12 caracteres, guardado en `attendances.session_code`).

Si llega dos veces la misma asistencia (misma persona, tipo de servicio, asignatura y horas) en menos de 60 segundos, por un doble clic o porque el navegador reenvió la petición al cortarse la conexión, la segunda responde `201` con la asistencia ya creada y el mismo `sessionCode`; no se guarda otra fila.

## Arquitectura

Capas clásicas de Spring: `controller` → `service` → `repository`, con `dto` para separar la API del modelo JPA (`entity`) y un `GlobalExceptionHandler` que devuelve errores con un formato único (`ApiError`).

```
src/main/java/com/aulataller/attendance
├── config       propiedades de configuración (app.rate-limit.*)
├── controller
├── dto
├── entity
├── exception    ApiException (cada excepción lleva su código HTTP) y GlobalExceptionHandler
├── repository
├── service
└── web          filtros: CORS, límite de peticiones y tamaño máximo de cuerpo
```

## Decisiones técnicas

- **Fechas:** `Attendance.createdAt` es un `Instant` guardado en una columna `timestamptz`, así que no depende de la zona horaria del servidor. `User.createdAt` es un `LocalDateTime` en la zona horaria de la JVM (UTC en el contenedor). No hay ninguna configuración de zona horaria en JDBC.
- **Migraciones con Flyway:** el esquema se versiona en `src/main/resources/db/migration` y se aplica al arrancar. Hibernate solo valida (`ddl-auto: validate`). Hay un único perfil; las diferencias entre entornos van por variables de entorno.
- **Usuarios activos:** la búsqueda por documento solo devuelve usuarios activos.
- **Límite de peticiones:** por IP y grupo de ruta, en memoria. La IP se toma solo de lo que escribe el proxy (`X-Real-IP` o el último valor de `X-Forwarded-For`), no de lo que pueda enviar el cliente. `HEAD` cuenta como `GET`. Los códigos de invitado y estudiante no suman intentos fallidos de código de rol, aunque estén vencidos.
- **Hecha para dormir:** sin tráfico el pool de conexiones baja a 0 y no hay tareas periódicas, para que el servicio pueda usar Railway Serverless. El límite de peticiones limpia su memoria al recibir peticiones, no con un hilo propio.
- **La base también puede dormir:** al arrancar, el pool no exige conexión inmediata y Flyway reintenta (`connect-retries`) hasta que PostgreSQL acepte conexiones; en ejecución no se guardan conexiones ociosas, así que tras un reinicio de la base la siguiente petición abre una nueva. Si la base no responde en 30 s, la API contesta 503 en vez de 500.
- **Sin sesión de base de datos en la vista** (`open-in-view: false`): los DTO se construyen dentro de la transacción del servicio.

## Configuración

La aplicación arranca solo con las variables que inyecta Railway:

| Variable | Uso |
| --- | --- |
| `PORT` | Puerto HTTP (8080 si no está) |
| `PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `PGPASSWORD` | Conexión a PostgreSQL |

Variables opcionales (todas tienen valor por defecto):

| Variable | Por defecto | Para qué |
| --- | --- | --- |
| `APP_CORS_ALLOWED_ORIGINS` | `*` | Orígenes permitidos, separados por coma. Conviene fijarlo al dominio exacto del frontend, sin barra final (`https://attendance-system-web-eight.vercel.app`). Admite comodines, pero `https://*.vercel.app` aceptaría cualquier sitio alojado en Vercel. Vacío equivale a `*` |
| `SWAGGER_ENABLED` | `false` | `true` publica `/swagger-ui.html` y `/v3/api-docs` |
| `APP_RATE_LIMIT_ENABLED` | `true` | Interruptor del límite de peticiones por IP |
| `APP_RATE_LIMIT_USER_LOOKUP_PER_MINUTE` | `120` | Consultas de usuario por IP y minuto |
| `APP_RATE_LIMIT_ATTENDANCE_PER_MINUTE` | `120` | Registros de asistencia por IP y minuto |
| `APP_RATE_LIMIT_USER_REGISTRATION_PER_MINUTE` | `30` | Altas de usuario por IP y minuto |
| `APP_RATE_LIMIT_ROLE_CODE_FAILURES` | `10` | Intentos fallidos de código de rol por IP antes de bloquear los códigos |
| `APP_RATE_LIMIT_ROLE_CODE_WINDOW_MINUTES` | `15` | Ventana de ese bloqueo |
| `APP_RATE_LIMIT_CLIENT_IP_HEADER` | vacío (automático) | Cabecera con la IP del cliente. Vacío: `X-Real-IP`; si no viene, el **último** valor de `X-Forwarded-For`; si no, la dirección de la conexión. Con un nombre de cabecera se usa el último valor de esa |
| `APP_RATE_LIMIT_MAX_ENTRIES` | `10000` | Tope de contadores en memoria |
| `APP_ATTENDANCE_DEDUP_SECONDS` | `60` | Segundos en los que una asistencia idéntica de la misma persona se trata como reenvío y devuelve la ya creada. `0` lo desactiva |
| `APP_MAX_BODY_BYTES` | `16384` | Tamaño máximo del cuerpo de una petición; `0` lo desactiva |
| `JAVA_TOOL_OPTIONS` | ver `Dockerfile` | Opciones de la JVM (heap, recolector) |

Un límite en `0` desactiva ese grupo. Catálogos y salud no tienen límite. Cualquier otro valor de `application.yaml` también se puede cambiar por variable de entorno (por ejemplo `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` o `SERVER_TOMCAT_THREADS_MAX`).

## Cómo ejecutarlo

Requisitos: Java 17 o superior y PostgreSQL.

```bash
# PostgreSQL local de ejemplo
docker run -d --name asistencia-pg -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=attendance -p 5432:5432 postgres:17-alpine

export PGHOST=localhost PGPORT=5432 PGDATABASE=attendance PGUSER=postgres PGPASSWORD=postgres
./mvnw spring-boot:run
```

Flyway crea las tablas al arrancar; los catálogos y los códigos de rol quedan vacíos y hay que cargarlos por SQL. Con `SWAGGER_ENABLED=true` la documentación interactiva queda en `http://localhost:8080/swagger-ui.html`.

## Pruebas

```bash
./mvnw test
```

No necesitan base de datos: los servicios se prueban con Mockito y los controladores con MockMvc. La prueba que levanta el contexto completo (`AttendanceSystemApplicationTests`) solo corre si están definidas las variables `PG*`.

## Docker y despliegue

```bash
docker build -t asistencia-api .
docker run --rm -p 8080:8080 \
  -e PGHOST=host.docker.internal -e PGPORT=5432 -e PGDATABASE=attendance \
  -e PGUSER=postgres -e PGPASSWORD=postgres asistencia-api
```

La imagen compila con Maven, ejecuta el jar extraído sobre Java 21 con un usuario sin privilegios y trae en `JAVA_TOOL_OPTIONS` los límites de memoria de la JVM (heap máximo de 160 MB).

Está pensada para un contenedor de 0,5 GB y 1 vCPU (`docker run --memory=512m --cpus=1`).

En Railway cada push a `main` despliega. Al existir un `Dockerfile` en la raíz, Railway construye con él en lugar de Railpack. Healthcheck recomendado: `GET /api/health`.

## Respaldos

Scripts para sacar una copia cifrada de la base y probar que se restaura: ver [`scripts/respaldo/README.md`](scripts/respaldo/README.md).

## Autor

Jhoan Londoño Escobar · [LinkedIn](https://www.linkedin.com/in/jhoan-londono-escobar)
