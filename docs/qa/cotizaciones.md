# Fase 2a — Cotizaciones y calidad de datos

La variante QA conserva los datos de la fase 1. Pruebas de red simulada:
- Respuesta parcial A/B: A se actualiza; el precio anterior de B se mantiene en caché y se indica el estado. B sin precio muestra «sin cotización».
- Respuesta vacía o precio ausente, no finito, cero o negativo: no reemplaza el precio válido. Los precios no positivos se consideran no utilizables para los instrumentos soportados.
- La caché antigua no puede retroceder una cotización; la recuperación limpia la marca de fallo.
- Se distingue el momento de llegada de la respuesta del timestamp del mercado. Una cotización de mercado abierto de más de 30 minutos, o una recepción de más de dos horas, se marca como caché; en mercado cerrado se conservan precios de cierre sin fingir que sean de hoy.
- Las alertas solo se evalúan con respuestas de esa consulta, timestamp de mercado reciente (30 min) y posterior a la creación de la alerta.
- No se escribe el histórico diario si falta una posición, su moneda o su cotización válida del día. El total visible advierte si es parcial o estimado.

## Smoke en dispositivo
1. Actualizá una lista que contenga distintos símbolos; confirmá que las cotizaciones muestran la hora de consulta.
2. Desconectá Wi-Fi y datos móviles, y actualizá manualmente. Los precios anteriores quedan marcados como caché y no aparecen falsos ceros. Revisá la pantalla de detalle y los widgets.
3. Reconectá y actualizá: los símbolos con respuesta recuperan su estado; una cotización de mercado cerrado no se marca como actual en tiempo real.
4. En una cartera con un símbolo aún sin precio, debe aparecer el aviso de total estimado. No debe guardarse un valor histórico parcial.
5. Revisá alertas y widgets con la app abierta/cerrada y con el teléfono plegado/desplegado.

No simula un mercado abierto durante el fin de semana. La revisión de CCL (pares, timestamps y feriados), coalescing, backoff y entrega efectiva de notificaciones quedan para la siguiente iteración.
