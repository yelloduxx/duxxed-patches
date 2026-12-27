package duxxed

import app.morphe.patcher.patch.*

val duxxed = patch(name="duxxed", description="Без рекламы. Товары на главной, три вкладки, поиск, сканер и иконка с уточкой.") {
    compatibleWith(target)
    execute {
        applyStandard()
        applyCatalog()
    }
}
