package app.stocktin.update

/** Las releases públicas pertenecen exclusivamente al paquete oficial, nunca a QA. */
object UpdatePolicy {
    const val PRODUCTION_PACKAGE = "app.stocktin"
    const val QA_PACKAGE = "app.stocktin.qa"

    fun allowsProductionUpdates(packageName: String): Boolean = packageName == PRODUCTION_PACKAGE
}
