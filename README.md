# Titan Athletics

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

# 2. Cargar tablas, restricciones y datos de prueba sobre titan_athletics
psql -U postgres -d titan_athletics -f Script/TitanAthletics.sql
```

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

## 4. Plantillas JRXML y compatibilidad con Jaspersoft Studio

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
├── Script/
│   └── TitanAthletics.sql
└── src/main/
    ├── java/org/example/titanathletics/
    │   ├── MainApp.java
    │   ├── Launcher.java
    │   ├── model/         # Entidades JPA y enums
    │   ├── dao/           # Consultas JPQL parametrizadas
    │   ├── database/      # JPAUtil (EntityManagerFactory único)
    │   ├── service/       # Reglas de negocio y bloqueo pesimista
    │   ├── controller/    # Controladores JavaFX
    │   └── report/        # DTOs y servicio JasperReports
    └── resources/
        ├── META-INF/persistence.xml
        ├── css/estilos.css
        ├── views/*.fxml
        └── reports/*.jrxml
```
