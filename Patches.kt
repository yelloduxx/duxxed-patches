package duxxed

import app.morphe.patcher.patch.*

val ads = patch(name="Без рекламы",description="Едадил без рекламных окон и баннеров. Штатная главная и кнопка загрузки чека.") {
    compatibleWith(target)
    execute { applyStandard() }
}

val minimal = patch(name="duxxed",description="Товары на главной, три нижние вкладки, поиск, сканер и иконка с уточкой.",default=false) {
    compatibleWith(target)
    dependsOn(ads)
    execute { applyCatalog() }
}
