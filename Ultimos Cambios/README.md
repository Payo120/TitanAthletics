# Últimos Cambios (Post-Defensa) — Evidencias Visuales

Capturas reales tomadas directamente desde la aplicación de escritorio **Titan Athletics** (JavaFX 21 + Hibernate/JPA + PostgreSQL + JasperReports 7.0.8) evidenciando los cambios solicitados por el docente:

1. **Etiquetas sin asterisco (`*`) en Planes de Membresía** (conservando las validaciones actuales).
2. **Modo oscuro global con persistencia (`java.util.prefs.Preferences`)** aplicable al instante sin perder datos de formularios a medio llenar y mantenido al navegar entre módulos y al reiniciar.
3. **Vista previa real de JasperReports dentro de la aplicación** con navegación por páginas, zoom y validación de filtros antes de previsualizar o exportar a PDF.

---

## 1. Planes de Membresía sin asteriscos (`*`) y validación activa

### 1.1 Etiquetas actualizadas (`Nombre del plan` y `Duración en días`) y control visible de tema
![Planes de Membresía sin asteriscos en modo claro](./01_planes_sin_asteriscos_claro.png)

### 1.2 Validación conservada al intentar guardar un plan sin nombre
![Validación al guardar plan sin nombre](./02_planes_validacion_sin_nombre.png)

---

## 2. Modo oscuro instantáneo y persistente entre módulos

### 2.1 Cambio a modo oscuro con formulario a medio llenar (conserva datos y legibilidad de campos vacíos)
![Modo oscuro conservando datos del formulario en Planes](./03_planes_modo_oscuro_formulario.png)

### 2.2 Módulo Miembros en modo oscuro (`ComboBox`, `DatePicker`, estados `Vigente`/`Vencido` y tabla)
![Módulo Miembros en modo oscuro](./04_miembros_modo_oscuro.png)

### 2.3 Módulo Clases Deportivas en modo oscuro (fila seleccionada, sincronización en tiempo real y QR legible)
![Módulo Clases Deportivas con QR en modo oscuro](./05_clases_qr_modo_oscuro.png)

---

## 3. Vista previa real de JasperReports y regla de filtros

### 3.1 Módulo Reportes PDF con botón «Vista previa» y tabla de resultados disponible
![Módulo Reportes PDF con botón Vista previa](./06_reportes_modo_oscuro_y_filtros.png)

### 3.2 Visor real de JasperReports dentro de la app (encabezado, columnas, totales, paginación, zoom y documento original)
![Vista previa real de JasperReports](./07_reportes_vista_previa_jasper.png)

### 3.3 Validación al modificar un filtro sin volver a consultar (exige actualizar antes de previsualizar o exportar)
![Aviso de filtros modificados antes de previsualizar](./08_reportes_aviso_filtros_modificados.png)
