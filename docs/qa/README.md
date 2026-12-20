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
4. Antes de instalar otro build QA, exportá una copia desde QA. Si Android rechaza la
   actualización por una firma distinta, desinstalá **solo QA**, instalá la nueva versión
   e importá esa copia. Sin una clave QA fija, GitHub Actions usa la clave debug de cada runner.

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
Para actualizar QA conservando sus datos entre builds, configurar un PKCS12 **distinto**
de producción en los secrets `STOCKTIN_QA_KEYSTORE_BASE64` y
`STOCKTIN_QA_KEYSTORE_PASSWORD` (alias `stocktin-qa`). Nunca reutilizar la clave oficial.
Las compilaciones de pull requests usan debug y no reciben secrets de QA ni producción.
