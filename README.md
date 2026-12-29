# execution-flow-analyxer

Плагин **Execution Flow** для IntelliJ IDEA помогает проследить путь HTTP-запроса в Java-приложении. Выберите Spring MVC метод, раскройте вызовы сервисов и проверьте, где меняется ExtendedState. Для проверки конкретного запроса запустите приложение со встроенным Java Agent.

## Установка

1. Скачайте **ExecutionFlow.zip** со [страницы релизов](https://github.com/phex-x/execution-flow-analyzer/releases). Оставьте архив упакованным.
2. В IntelliJ IDEA откройте **Settings → Plugins → ⚙ → Install Plugin from Disk** и выберите ZIP.
3. Перезапустите IDE, если она предложит это сделать. Откройте Java-проект и дождитесь индексации.
4. Перейдите в **View → Tool Windows → Execution Flow**. Выберите маршрут и представление.

Проверено в тестовой песочнице IntelliJ IDEA Ultimate 2024.2.1 на macOS. Требуется Java-плагин IDEA. Для анализируемого приложения используйте JDK 17. Подробности и ограничения собраны в [руководстве](docs/user-guide.md).

## Как читать граф

| Представление | Что можно проверить |
| --- | --- |
| Call Graph | Какие методы могут выполниться, где есть ветвление и рекурсия |
| Data Flow | Как выражения попадают в параметры методов |
| State Flow | Какие переходы, Guard и Action объявлены в проекте |
| ExtendedState | Где читают, записывают и удаляют ключи |
| Runtime Calls | Какой метод вызвал следующий и сколько заняло выполнение |
| Runtime State | Какие состояния изменились, какой Guard отказал и где возникла ошибка |
| Runtime Keys | Как менялся ключ в конкретной карте |

Колесо мыши меняет масштаб, перетаскивание сдвигает диаграмму. Двойной щелчок сворачивает поддерево. Щелчок по узлу открывает исходник, если он найден. Поиск работает по Enter.

## Первый запрос

Откройте этот репозиторий как проект Gradle. Для записи выберите конфигурацию **Application**, главный класс **demo.Demo**, модуль **spring-demo.main**, JDK 17. В панели включите **Агент** и укажите пакет **demo.** с точкой. Запустите конфигурацию кнопкой Run.

```sh
curl -H 'Content-Type: application/json' \
  -d '{"clientId":73,"scenario":"clear"}' \
  http://localhost:8080/orders
```

Ответ приложения — **COMPLETED**. Нажмите **Прочитать трассу**, выберите Trace ID и откройте Runtime Keys. С разрешённой записью чисел история clientId показывает запись 73, чтение, замену на 74 и удаление. Для отказа Guard замените clear на deny.

```mermaid
stateDiagram-v2
    NEW --> CREATED : CREATE
    CREATED --> VALIDATED : VALIDATE
    VALIDATED --> PROCESSING : PROCESS
    PROCESSING --> COMPLETED : COMPLETE
    VALIDATED --> REJECTED : REJECT
```

Агент включается по запросу. По умолчанию значения замаскированы. Имена методов, символьные ключи и позиции в коде попадают в локальный файл даже при маскировании. [Формат, лимиты и очистка](docs/runtime-tracing.md).

## Сборка из исходников

Нужны JDK 17 и локальная IDEA с Java SDK. Gradle Wrapper входит в репозиторий.

```sh
git clone git@github.com:phex-x/execution-flow-analyzer.git
cd execution-flow-analyzer
./gradlew check assemble :plugin:buildPlugin -PideaHome="/Applications/IntelliJ IDEA.app/Contents"
```

В Linux укажите каталог IDE с подкаталогами lib и plugins. В Windows используйте gradlew.bat. Готовый архив находится в **plugin/build/distributions/ExecutionFlow.zip**. Для запуска отдельной песочницы используйте **./gradlew :plugin:runIde** с тем же параметром ideaHome.

## Границы анализа

Статические ветки показывают возможные вызовы. Совпадение сигнатуры в трассе не доказывает прохождение конкретного условия. Анализ DSL охватывает весь проект. При передаче управления через прокси, очереди и другие потоки часть связей может отсутствовать.

[Архитектура](docs/architecture.md) · [Java PSI](docs/static-analysis.md) · [State Machine](docs/state-machine.md) · [Динамическая трассировка](docs/runtime-tracing.md) · [Лицензия MIT](LICENSE)
