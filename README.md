# Titan Athletics

> **Evidencias de los últimos cambios (post-defensa):** consulta directamente la carpeta [`Ultimos Cambios/`](Ultimos%20Cambios/) para ver las capturas de pantalla de Planes sin asteriscos, Modo oscuro persistente y Vista previa real de JasperReports.

Aplicación de escritorio para la administración de **membresías, clases deportivas, reservas, control de asistencia y reportes PDF** de un centro deportivo.

Desarrollada para la asignatura **Programación de Escritorio** (segundo año de Ingeniería en Sistemas).

## Equipo de desarrollo

- **José Alessandro Torres Parodi** — Responsable del proyecto
- **Zahid Benjamín Reyes López**
- **Rafael Amador Pérez**

---

## Requisitos

- **JDK 21** (Eclipse Temurin / OpenJDK 21)
- **Apache Maven 3.9+** (o el Maven integrado de IntelliJ IDEA)
- **PostgreSQL 15 o superior** (probado en PostgreSQL 18)
- **IntelliJ IDEA** (opcional, recomendado para abrir y ejecutar el proyecto)
- **Scene Builder** (opcional, para editar las vistas en `src/main/resources/views/*.fxml`)
- **Jaspersoft Studio 7.0.8** (opcional, únicamente si se desean editar las plantillas `.jrxml`; la aplicación compila y genera los PDF sin tener Studio instalado)

---

## 1. Preparar la base de datos en PostgreSQL

El esquema y los datos ficticios con fechas relativas al día de carga están en [`Script/TitanAthletics.sql`](Script/TitanAthletics.sql).

### Opción A — Desde terminal (`psql`)

```powershell
# 1. Crear la base de datos local
psql -U postgres -c "CREATE DATABASE titan_athletics WITH ENCODING 'UTF8';"

# 2. Cargar tablas, restricciones y datos de prueba sobre titan_athletics (instalación limpia)
psql -U postgres -d titan_athletics -f Script/TitanAthletics.sql
```

### Actualizar una base de datos existente (sin borrar datos)

Si ya tenés una base `titan_athletics` con miembros, clases y reservas creadas, ejecutá únicamente el script incremental [`Script/Migracion_Solicitudes_QR.sql`](Script/Migracion_Solicitudes_QR.sql), que agrega la tabla `solicitud_reserva_qr` y sus índices preservando todos los registros actuales:

```powershell
psql -U postgres -d titan_athletics -f Script/Migracion_Solicitudes_QR.sql
```

*(En **pgAdmin**: abrir **Tools -> Query Tool** sobre `titan_athletics`, cargar `Script/Migracion_Solicitudes_QR.sql` y presionar `F5`.)*

### Opción B — Desde pgAdmin

1. En **Databases**, clic derecho -> **Create -> Database...** y crear la base `titan_athletics` con codificación `UTF8`.
2. Seleccionar la base `titan_athletics` y abrir **Tools -> Query Tool**.
3. Abrir el archivo `Script/TitanAthletics.sql` y ejecutarlo (`F5`).

> **Nota:** `persistence.xml` utiliza `hibernate.hbm2ddl.auto=validate`, por lo que las tablas deben crearse ejecutando `Script/TitanAthletics.sql` antes de iniciar la aplicación.

---

## 2. Configurar variables de entorno

No se almacenan contraseñas reales en el repositorio. `JPAUtil` lee la conexión desde estas variables de entorno:

| Variable      | Ejemplo                                              | Descripción                         |
|---------------|------------------------------------------------------|-------------------------------------|
| `DB_URL`      | `jdbc:postgresql://localhost:5432/titan_athletics`   | Cadena JDBC hacia PostgreSQL        |
| `DB_USER`     | `postgres`                                           | Usuario de PostgreSQL               |
| `DB_PASSWORD` | `tu_contrasena_local`                                | Contraseña local de PostgreSQL      |

### En PowerShell (Windows)

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/titan_athletics"
$env:DB_USER = "postgres"
$env:DB_PASSWORD = "tu_contrasena_local"
```

### En CMD (Windows)

```cmd
set DB_URL=jdbc:postgresql://localhost:5432/titan_athletics
set DB_USER=postgres
set DB_PASSWORD=tu_contrasena_local
```

### En IntelliJ IDEA

1. Ir a **Run -> Edit Configurations...**
2. Seleccionar la configuración de ejecución (Maven `javafx:run` o la clase `Launcher`).
3. En **Environment variables**, definir:
   `DB_URL=jdbc:postgresql://localhost:5432/titan_athletics;DB_USER=postgres;DB_PASSWORD=tu_contrasena_local`
4. Aplicar y guardar.

---

## 3. Abrir en IntelliJ IDEA y ejecutar

1. En IntelliJ IDEA elegir **File -> Open...** y seleccionar el archivo `pom.xml` (abrir como proyecto Maven).
2. Verificar en **Project Structure** que el SDK del proyecto sea **JDK 21**.
3. Ejecutar desde la terminal integrada o el panel **Maven**:

```powershell
# Compilar y empaquetar
mvn clean package

# Ejecutar la aplicación JavaFX
mvn javafx:run
```

> Si deseas ejecutar directamente con el botón **Run** desde IntelliJ IDEA sin configurar argumentos manuales de módulos JavaFX, también puedes ejecutar `org.example.titanathletics.Launcher` (o usar el objetivo Maven `javafx:run`, configurado con la clase principal `org.example.titanathletics.MainApp`).

---

## 4. Reservas desde celular con QuickChart QR y Google Forms API

El módulo **Clases Deportivas** integra dos servicios web externos publicados para que un miembro pueda solicitar una reserva desde su celular (incluso usando **datos móviles**, fuera del Wi-Fi de la laptop):

1. **QuickChart QR Code API** (`https://quickchart.io/qr?text=...&size=300&format=png`): genera la imagen PNG del código QR de forma asíncrona directamente en el panel en tiempo real de `clases-view.fxml` y en el visor ampliado **«Ampliar QR para reservar»**.
2. **Google Forms + Google Forms API (`forms.responses.list`)**: recibe las solicitudes con el correo verificado de Google del miembro y sincroniza en **tiempo real cada 10 segundos** (o manualmente al pulsar **«Actualizar»**). Si el correo aún no está registrado en `miembro`, puede **dar de alta automáticamente al nuevo miembro y confirmar su reserva en la misma transacción**, validando plan, documento único, membresía, duplicados y cupo con `ReservaService`.

### Paso 1 — Crear y publicar un único Google Form

Se usa **un solo formulario** para todas las clases:

1. Crea un nuevo formulario en [Google Forms](https://forms.google.com/) (por ejemplo: *Titan Athletics — Solicitud de reserva de clase*).
2. Agrega estos campos (todos opcionales salvo que desees obligar alguno manualmente):
   - **ID de clase** (`Respuesta corta`) — prerrellenado con el ID numérico de PostgreSQL de la clase.
   - **Clase seleccionada** (`Respuesta corta`) — prerrellenado con actividad, instructor, fecha, hora y cupos disponibles.
   - **Clases disponibles en horario** (`Desplegable`) — lista de referencia de clases futuras con cupo (permite elegir una clase por su prefijo `<ID> | ...` si se abre sin QR).
   - **Nombre completo** (`Respuesta corta`) — requerido automáticamente en Java si el correo aún no existe en `miembro`.
   - **Documento de identificación** (`Respuesta corta`) — requerido automáticamente para alta de nuevo miembro (`UNIQUE` en `miembro.documento`).
   - **Teléfono** (`Respuesta corta`) — opcional.
   - **Plan de membresía** (`Desplegable`) — con los planes de `plan_membresia` (`Plan Semanal`, `Plan Mensual`, `Plan Trimestral`, `Pase Diario`).
3. En la pestaña **Configuración**:
   - En **Respuestas -> Recopilar direcciones de correo electrónico**, selecciona **Verificadas** (esto obliga a iniciar sesión con Google y llena `respondentEmail` en la API).
   - **Permitir la edición de respuestas:** **Desactivado**.
   - **Limitar a 1 respuesta:** **Desactivado** (así el mismo miembro puede solicitar distintas clases).
   - En **Presentación -> Mensaje de confirmación**, escribe exactamente:
     > `Solicitud recibida. Recepción confirmará tu reserva según la vigencia de tu membresía y los cupos disponibles`
4. Publica el formulario para que cualquier usuario con cuenta de Google pueda abrirlo desde su teléfono.

### Paso 2 — Obtener el enlace prerrellenado y distinguir los identificadores

Google Forms utiliza **dos tipos distintos de identificadores** que no son intercambiables:

| Dato | Para qué sirve | Cómo se ve | Dónde se obtiene |
|------|----------------|------------|------------------|
| `google.form.id` | Consultar **Google Forms API** (`forms.responses.list`) | `1AbCdEf...` | En la URL de **edición** del formulario: `https://docs.google.com/forms/d/<FORM_ID>/edit` |
| `entry.<numero>` | **Solo para prerrellenar** el enlace del QR (`google.form.url.plantilla`) | `entry.1082332123` | Menú `⋮` del editor -> **Obtener vínculo prellenado** |
| `questionId` | **Solo para leer respuestas** desde Google Forms API (`google.form.question.*`) | `3a8f12c4` | En el JSON que devuelve `forms.responses.list` (o `forms.get`) |

1. **Conseguir la plantilla prerrellenada (`entry.<numero>`):**
   - En el editor del formulario, pulsa el menú `⋮` (arriba a la derecha) -> **Obtener vínculo prellenado**.
   - Escribe `ID_PRUEBA` en *ID de clase* y `DETALLE_PRUEBA` en *Clase seleccionada*.
   - Pulsa **Obtener vínculo** y **Copiar vínculo**.
   - En el enlace copiado, reemplaza `ID_PRUEBA` por `{claseId}` y `DETALLE_PRUEBA` por `{claseDetalle}`, por ejemplo:
     `https://docs.google.com/forms/d/e/1FAIpQL.../viewform?usp=pp_url&entry.111111111={claseId}&entry.222222222={claseDetalle}`
2. **Conseguir los `questionId` para la API:**
   - Abre el enlace de prueba del paso anterior y envía **1 respuesta de prueba** (con un ID inexistente como `999999` o una prueba controlada).
   - Abre la documentación interactiva [Google Forms API — `forms.responses.list`](https://developers.google.com/workspace/forms/api/reference/rest/v1/forms.responses/list), usa el panel **Try this API**, pega tu `formId` (el de la URL `/edit`) y ejecútalo con el permiso `https://www.googleapis.com/auth/forms.responses.readonly`.
   - En el JSON devuelto, dentro de `responses[0].answers`, verás la clave exacta (`questionId`) asociada al valor `999999` (ese es `google.form.question.claseId`) y la clave asociada a `DETALLE_PRUEBA` (ese es `google.form.question.claseDetalle`).

### Paso 3 — Habilitar Google Forms API y crear credenciales OAuth de escritorio

1. Entra a [Google Cloud Console](https://console.cloud.google.com/) y crea o selecciona un proyecto.
2. Ve a **APIs y servicios -> Biblioteca**, busca **Google Forms API** y pulsa **Habilitar**.
3. Ve a **APIs y servicios -> Pantalla de consentimiento de OAuth**:
   - Elige **Externo** (en modo *Prueba*).
   - En **Permisos (Scopes)** agrega: `https://www.googleapis.com/auth/forms.responses.readonly`.
   - En **Usuarios de prueba** agrega la cuenta de Google que es dueña o editora del formulario (la cuenta que autorizarás en la laptop).
4. Ve a **APIs y servicios -> Credenciales -> Crear credenciales -> ID de cliente de OAuth**:
   - Tipo de aplicación: **Aplicación de escritorio** (*Desktop app*).
   - Descarga el archivo JSON generado y guárdalo en el proyecto como:
     `config/google-oauth-credentials.local.json`

### Paso 4 — Configuración lista de fábrica (cero archivos locales requeridos)

El proyecto ya trae configurados en el classpath ([`src/main/resources/config/google-forms-publico.properties`](src/main/resources/config/google-forms-publico.properties)) tanto el **enlace público prerrellenado del Google Form** como el **feed CSV de solo lectura de la hoja de respuestas vinculada** (sin ningún secreto ni credenciales OAuth).

Gracias a esto, **cualquier persona (compañeros o docente) puede clonar/actualizar el repositorio y ejecutar la aplicación directamente** y obtendrá de inmediato:
- Códigos QR en vivo con QuickChart para todas las clases futuras disponibles.
- Sincronización automática en tiempo real (cada 10 segundos y con el botón **Actualizar**) de reservas y altas de nuevos miembros enviados desde cualquier celular.

*(Opcional)* Solo si deseas conectar la aplicación a otro Google Form propio o usar Google Forms API mediante OAuth en tu equipo, copia [`config/google-forms.example.properties`](config/google-forms.example.properties) como `config/google-forms.local.properties` y completa los marcadores:

```properties
google.form.id=REEMPLAZAR_CON_FORM_ID_EDITABLE
google.form.url.plantilla=https://docs.google.com/forms/d/e/REEMPLAZAR_CON_ID_PUBLICO/viewform?usp=pp_url&entry.111111111={claseId}&entry.222222222={claseDetalle}
google.form.question.claseId=REEMPLAZAR_CON_QUESTION_ID_CLASE_ID
google.form.question.claseDetalle=REEMPLAZAR_CON_QUESTION_ID_CLASE_DETALLE
google.form.question.claseOpcion=REEMPLAZAR_CON_QUESTION_ID_CLASE_OPCION
google.form.question.nombreCompleto=REEMPLAZAR_CON_QUESTION_ID_NOMBRE
google.form.question.documento=REEMPLAZAR_CON_QUESTION_ID_DOCUMENTO
google.form.question.telefono=REEMPLAZAR_CON_QUESTION_ID_TELEFONO
google.form.question.planMembresia=REEMPLAZAR_CON_QUESTION_ID_PLAN
google.oauth.credentials.path=config/google-oauth-credentials.local.json
google.oauth.token.path=config/google-oauth-token.local.json
```

- **Dónde se guardan secretos y tokens:** en la carpeta `config/` local (`google-forms.local.properties`, `google-oauth-credentials.local.json` y `google-oauth-token.local.json`, este último creado automáticamente al autorizar en el navegador).
- **Seguridad en Git:** `.gitignore` ya excluye `config/*.local.properties` y `config/*.local.json`, por lo que nunca se suben al repositorio.
- *(Opcional)* Si deseas guardar el `.properties` en otra ruta, define la variable de entorno `GOOGLE_FORMS_CONFIG`.

### Paso 5 — Preparar la prueba con tu celular y ejecutar desde IntelliJ

1. Ejecuta `Script/Migracion_Solicitudes_QR.sql` sobre `titan_athletics` (si es base existente) o `Script/TitanAthletics.sql` (si es instalación nueva).
2. Inicia la aplicación desde IntelliJ (`org.example.titanathletics.Launcher` o tarea Maven `javafx:run`) con `DB_URL`, `DB_USER` y `DB_PASSWORD` configurados.
3. En el módulo **Miembros**, crea o edita un miembro **Vigente** asignándole exactamente el **mismo correo de Google** con el que responderás el formulario desde tu celular.
4. En **Clases Deportivas**, selecciona una clase futura con **2 cupos disponibles** y pulsa **Mostrar QR para reservar**.
5. Escanea el QR con tu celular (con Wi-Fi o **datos móviles**), verifica que la clase venga prerrellenada y envía el formulario con tu cuenta de Google.
6. En JavaFX, pulsa **Actualizar**: la primera vez se abrirá el navegador en la laptop para autorizar `forms.responses.readonly` con la cuenta dueña del formulario. Al finalizar, la reserva quedará confirmada en PostgreSQL, la clase pasará a **1 cupo disponible** y la reserva aparecerá en el módulo **Reservas**.

---

## 5. Plantillas JRXML y compatibilidad con Jaspersoft Studio

Las cuatro plantillas editables están en `src/main/resources/reports/`:

- `src/main/resources/reports/membresias.jrxml`
- `src/main/resources/reports/reservas_por_clase.jrxml`
- `src/main/resources/reports/control_asistencia.jrxml`
- `src/main/resources/reports/resumen_actividad.jrxml`

- **Versión de JasperReports en `pom.xml`:** `7.0.8` (`jasperreports`, `jasperreports-pdf` y `jasperreports-fonts`).
- **Versión compatible de Jaspersoft Studio:** **Jaspersoft Studio 7.0.8**.
- Las plantillas utilizan la fuente `DejaVu Sans` (incluida en `jasperreports-fonts:7.0.8`) para asegurar tildes y eñes correctas en los PDF exportados.

### Definiciones de los indicadores de reportes

- **Vigencia inclusiva de membresía:** `fecha_fin = fecha_inicio + duración_en_días - 1`. Tanto el día de inicio como el día de fin están incluidos. Antes de `fecha_inicio`, la membresía todavía no está vigente.
- **Membresías activas y vencidas (`membresias.jrxml`):** respecto a la **fecha de corte**, *Activo* significa `fecha_inicio <= fecha_corte <= fecha_fin` y *Vencido* significa `fecha_corte > fecha_fin`. Se excluyen las membresías cuya `fecha_inicio` es posterior a la fecha de corte.
- **Reservas por clase (`reservas_por_clase.jrxml`):** muestra únicamente las reservas en estado `CONFIRMADA` de la clase seleccionada junto con el cupo máximo, total reservado y cupos disponibles (estos totales siempre se imprimen aunque la clase no tenga inscritos).
- **Control de asistencia (`control_asistencia.jrxml`):** filtra reservas `CONFIRMADA` de clases cuya fecha esté dentro del período inclusivo (y opcionalmente una clase específica), distinguiendo `Pendiente` de `Ausente` y calculando totales separados de `Presentes`, `Ausentes` y `Pendientes`.
- **Resumen de actividad (`resumen_actividad.jrxml`):** usa **fechas inclusivas** `[fecha_desde, fecha_hasta]` y calcula:
  1. **Miembros activos al cierre del período:** miembros cuya vigencia cubre la fecha `fecha_hasta` (`fecha_inicio <= fecha_hasta <= fecha_fin`).
  2. **Clases programadas dentro del rango:** clases cuya `fecha` está entre `fecha_desde` y `fecha_hasta` (ambas inclusivas).
  3. **Reservas registradas dentro del rango:** registros en `reserva` cuya `fecha_registro` se creó entre `fecha_desde 00:00:00` y `fecha_hasta 23:59:59` (incluye tanto reservas `CONFIRMADA` como `CANCELADA`).

---

## Estructura del proyecto

```text
titan-athletics/
├── pom.xml
├── README.md
├── config/
│   └── google-forms.example.properties  # Plantilla sin secretos para QR y Google Forms
├── Script/
│   ├── TitanAthletics.sql               # Esquema inicial completo y datos de prueba
│   └── Migracion_Solicitudes_QR.sql     # Script incremental seguro para bases existentes
└── src/main/
    ├── java/org/example/titanathletics/
    │   ├── MainApp.java
    │   ├── Launcher.java
    │   ├── model/         # Entidades JPA (incluye SolicitudReservaQr) y enums
    │   ├── dao/           # Consultas JPQL parametrizadas
    │   ├── database/      # JPAUtil (EntityManagerFactory único)
    │   ├── integracion/   # HttpClientUtil, QuickChartQrClient, GoogleOAuthDesktopClient y GoogleFormsApiClient
    │   ├── service/       # Reglas de negocio, bloqueo pesimista y sincronización QR
    │   ├── controller/    # Controladores JavaFX y diálogo modal de QR
    │   └── report/        # DTOs y servicio JasperReports
    └── resources/
        ├── META-INF/persistence.xml
        ├── css/estilos.css
        ├── views/*.fxml
        └── reports/*.jrxml
```
