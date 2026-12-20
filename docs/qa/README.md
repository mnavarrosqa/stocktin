# Stocktin QA — pruebas sin tocar producción

Stocktin QA (`app.stocktin.qa`) se instala junto a Stocktin (`app.stocktin`).
Tiene nombre e icono distintos, almacenamiento privado propio y widgets separados.
No consulta ni instala releases oficiales. Las cotizaciones pueden seguir usando Yahoo Finance.

## Instalación
1. Abrí el build de la rama de prueba en GitHub Actions y descargá el artifact
   `stocktin-qa-apk` (ZIP). Extraé `stocktin-qa.apk`, este manual y los JSON de prueba.
2. Abrí el APK en Android. Si lo pide, permití la instalación desde esa fuente.
3. Abrí **Stocktin QA** (icono violeta). En Ajustes debe figurar una versión terminada en `-qa`.
   La app oficial y sus datos deben permanecer intactos.
4. Si Android rechaza actualizar una QA existente, puede ser por un certificado debug distinto.
   Exportá y verificá una copia de los datos de QA antes de desinstalar **solo Stocktin QA**.
   Instalá el APK nuevo e importá la copia. **Nunca desinstales Stocktin oficial** para resolverlo.
   Si no podés exportar la copia, no desinstales QA sin aceptar que sus datos podrían perderse.

## Smoke y regresión de integridad
Usá solo **Stocktin QA**. No hace falta una cartera real.

| Paso | Resultado esperado |
| --- | --- |
| Recuperar `cartera-prueba-v1.json` en Ajustes | Lista «Mi lista QA», 10 AAPL con costo unitario 100; nota de prueba. |
| Registrar compra de 2 AAPL a 120, con fecha de hoy | 12 AAPL, costo promedio 103,33. |
| Eliminar esa operación | Vuelve a 10 AAPL a 100. |
| Registrar una venta de 3 AAPL a 110 | Quedan 7 AAPL a 100. |
| Intentar vender 8 AAPL | Rechazada, conserva 7. |
| Intentar una operación futura | Rechazada. |
| Exportar una copia de QA, volver a importarla | Se conservan las posiciones, operaciones y notas. |
| Intentar recuperar `copia-incompleta.json` | Rechazada; datos existentes intactos. |
| Recuperar otra vez la copia v1 | Se reemplazan los datos de QA; queda disponible la copia anterior. |
| Guardar la copia anterior y recuperarla | Vuelven los datos anteriores de QA. |
| Cerrar/reabrir, plegar/desplegar el Motorola Razr Fold y probar widgets | Los datos persisten, interfaz adaptable y widgets propios de QA. |
| Revisar Ajustes y abrir Stocktin oficial | QA no ofrece actualizar desde releases oficiales; Stocktin oficial conserva sus datos. |

La importación de un JSON v1 prueba la compatibilidad de backups, no una actualización
in situ de la aplicación de producción.

## Desarrollo y firma
`./gradlew testQaUnitTest assembleQa` genera el APK de pruebas.

Los pushes a ramas de prueba y las ejecuciones manuales distribuyen un APK firmado con la clave
debug del runner, sin configurar secrets. Los pull requests prueban QA pero no publican el APK.
La firma debug puede cambiar entre compilaciones: el ZIP incluye `CERT_SHA256.txt`,
`SIGNING.txt` y `SHA256SUMS.txt` para identificar el paquete. No reutilizar la firma oficial.
La instalación de un APK con certificado diferente requiere respaldar los datos antes de
reinstalar Stocktin QA; no permite actualizarlo directamente encima de otra firma.
