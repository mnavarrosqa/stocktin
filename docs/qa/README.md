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
4. Para pasar desde las antiguas compilaciones debug a la firma permanente, exportá primero
   una copia de QA. Desinstalá **solo Stocktin QA**, instalá el primer APK con firma permanente
   e importá esa copia. En adelante, instalá los APK posteriores sobre QA sin desinstalar.
   No desinstales Stocktin oficial. Si Android rechaza en adelante una actualización,
   compará el certificado y la versión; no borres datos para resolver el error.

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
Para provisionar una sola vez un PKCS12 independiente de producción, ejecutá
`bash scripts/setup-qa-signing.sh` en un equipo propio con GitHub CLI autenticado como
administrador de este repo, JDK 17 y OpenSSL. El script conserva una copia local privada,
carga los secrets `STOCKTIN_QA_KEYSTORE_BASE64` y `STOCKTIN_QA_KEYSTORE_PASSWORD` y fija
la huella pública en la variable `STOCKTIN_QA_CERT_SHA256`. No imprime contraseñas ni
reemplaza una configuración previa. Guardá ambos archivos de la copia local cifrados fuera del repo.

Los pushes a ramas de prueba y ejecuciones manuales pueden distribuir QA solo si el certificado
coincide con esa huella. El ZIP incluye `CERT_SHA256.txt` y `SHA256SUMS.txt`. Si faltan todos
los datos de firma, CI prueba con debug sin distribuir; una configuración parcial o una huella
diferente abortan la entrega. Los pull requests usan debug sin recibir secrets ni publicar APKs.
Nunca reutilizar la firma oficial.
