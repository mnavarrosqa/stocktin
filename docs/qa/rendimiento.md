# QA: actualizaciones y CCL

Estos cambios continúan las ramas de integridad y fiabilidad de cotizaciones; no implican un despliegue de producción.

- Si una actualización de app/widget está en curso, las peticiones simultáneas comparten la respuesta de los símbolos en común. Los símbolos adicionales se consultan después; una respuesta parcial o fallida no se reintenta en bucle.
- La cotización completa sigue siendo nueva en cada petición. Solo el minigráfico puede reutilizarse durante 5 minutos (máximo 256 símbolos). Si falta la cotización completa, el gráfico debe consultarse de nuevo; no se usa el precio anterior como uno nuevo.
- Los gráficos de cotizaciones se limitan a seis peticiones simultáneas. Los errores HTTP 429/500/502/503/504 de Yahoo activan una pausa en memoria (30 s, duplicando hasta 5 min, o más si Retry-After lo indica; límite de un día para la cabecera). No se bloquea FRED ni el calendario.
- La pantalla Mercados comparte la consulta periódica de primer plano con las listas; los movimientos de cada categoría se solicitan como máximo una vez cada dos minutos.
- El trabajo periódico puede ahorrar consultas si todos los símbolos realmente usados tienen un mercado conocido cerrado. Si hay cripto, monedas o mercados desconocidos, se mantiene la frecuencia configurada. Se conservan los horarios existentes (no hay calendario de feriados verificado). Ante un fallo total, WorkManager reintenta hasta dos veces, con pausa exponencial de al menos un minuto; no reintenta una respuesta parcial.
- CCL: mediana de al menos dos pares ARS/USD con cotizaciones válidas de la misma fecha argentina y en una ventana común de 30 minutos. Se muestra la fecha/hora del dato más antiguo de la muestra, no la hora de actualización. No se calcula brecha si el oficial está desfasado, ni variación si faltan cierres previos de los mismos pares. Los ratios existentes no se modificaron ni se validaron externamente; es una estimación, no una cotización ejecutable.

## Pruebas automatizadas y manuales

1. Dos consumidores simultáneos (idénticos/superpuestos): un solo pedido por símbolo compartido; cancelar uno no cancela al otro.
2. Simular 429 y 503; respetar Retry-After y no reintentar autenticación por límites. Validar expiración/LRU del minigráfico y que un precio completo nuevo no queda bloqueado por la caché.
3. Simular caída de ambos endpoints con minigráfico cacheado: no devolver un precio nuevo; conservar estado de caché en Repository.
4. Simular pares con moneda errónea, timestamps desfasados, caché fallida y cierres de otra fecha. CCL y brecha deben quedar vacíos donde no son comparables.
5. En un Motorola, probar la app/widget en simultáneo, navegar a Mercados, desconectar datos y reconectar; verificar los avisos de caché, recuperación y que el total combinado de la cartera no aparece si falta CCL.
6. Medir tráfico real, duración y batería antes/después con la misma lista de símbolos y condiciones. Las pruebas simuladas no son una medición real ni verifican Yahoo o los ratios de ADR.
7. La APK QA se publicará únicamente con la firma estable configurada; no se modifica el updater o la firma de producción.
