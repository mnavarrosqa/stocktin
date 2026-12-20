# Stocktin — Market Pro / Essential (fase inicial)

Rediseño visual aprobado tras los mocks de diciembre de 2026. No se modifica almacenamiento, firma, updater ni ratios de ADR. Las pantallas siguen siendo Compose nativo.

- Paleta clara Essential / oscura Market Pro. Material You sigue disponible (si ya se eligió, se respeta); verde Stocktin por defecto si no hay preferencia guardada.
- Inicio: encabezado compacto con búsqueda, actualización y acciones de listas; tarjetas de índices y CCL estimado; prioridad de cartera en claro y mercados en oscuro. CCL muestra lo disponible con las reglas de fiabilidad anteriores y permite abrir Mercados para consultarlo; no suma peticiones CCL desde Listas.
- Navegación con destinos visibles Listas, Mercados, Cartera, Ajustes. La búsqueda se abre desde el encabezado. Cartera permite seleccionar la moneda si hay más de una, ver el historial y posiciones, y entrar al detalle/edición existentes.
- Historial diario real guardado (1M, 3M, 1A, Todo), no datos intradía inventados. Si no hay datos suficientes, aviso. Cuando se oculta el saldo se oculta también el gráfico absoluto. No se mezclan sumas por moneda salvo la estimación USD con CCL sincronizado ya existente.
- En plegables medianos, barra abajo para preservar el ancho; en anchos grandes, rail lateral. Se conserva lista/detalle y la separación de la bisagra.

## Validación

- Roborazzi: lista clara/oscura, nuevo destino Cartera y ocultación/restauración de historial, lista con saldo oculto, editar listas y sugerencias, mercado, detalle, búsqueda, ajustes, tablet y foldable.
- Prueba en dispositivo: plegar/desplegar desde Listas, Cartera y detalle; verificar las cuatro pestañas, búsqueda, refresco manual, arrastrar/ordenar, quitar/Deshacer, edición y alta de posición, alertas y widgets. Validar fuente grande y pantallas angostas, cambio claro/oscuro/Material You, caché y falta de cotizaciones, historial vacío/monedas múltiples y ocultación de saldos.
- Capturas de ejemplo: datos simulados SOLO en pruebas. No son una medición en el Motorola ni una publicación en producción.
