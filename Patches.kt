package duxxed

import app.morphe.patcher.patch.*

val ads = patch(name="Без рекламы", description="Актуальный дизайн Едадила, только без рекламы. Всё выглядит как в оригинале.", default=false) {
    compatibleWith(target)
    execute { applyBase() }
    finalize { finishHome() }
}

val classic = patch(name="Старое меню", description="Старый дизайн без рекламы. Пять вкладок и три кнопки — «Поиск», «Товары» и «Загрузить чек».", default=false) {
    compatibleWith(target)
    dependsOn(ads)
    finalize { applyClassicUnlessCatalog() }
}

val minimal = patch(name="duxxed", description="Упрощённый дизайн без рекламы. На главной сразу товары, внизу три вкладки — «Главная», «Выгода» и «Пэй».", default=false) {
    compatibleWith(target)
    dependsOn(ads)
    execute { applyCatalog() }
}
