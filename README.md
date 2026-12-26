# Resource Mix

Собери свой ресурспак прямо в Minecraft Java Edition. Возьми меч из одного пака, тотем из другого и оставь всё остальное как в любимой основе. Менять основу можно в любой момент.

**[Скачать мод для Fabric](https://github.com/ImNeNefor/ResourceMix/releases/latest)** · [Как собрать из исходников](#сборка) · [Сообщить об ошибке](https://github.com/ImNeNefor/ResourceMix/issues)

![Выбор текстуры алмазного меча из встроенных тем Resource Mix](docs/preview.png)

## Установка

1. Установи [Fabric Loader](https://fabricmc.net/use/installer/) и скачай [Fabric API](https://modrinth.com/mod/fabric-api/versions) под свою версию игры.
2. Скачай **один** JAR из таблицы. Положи его и Fabric API в папку `mods` своего профиля. При обновлении убери старый JAR мода.
3. Запусти игру и нажми **K** (русская **Л**). Кнопку можно поменять в самом редакторе или в настройках управления Minecraft.

| Minecraft | Java | Resource Mix 1.3.1 |
| --- | --- | --- |
| 1.21.11 | 21+ | [Скачать JAR](https://github.com/ImNeNefor/ResourceMix/releases/download/v1.3.1/ResourceMix-1.3.1-fabric-1.21.11.jar) |
| 1.16.5 | 17+ | [Скачать JAR](https://github.com/ImNeNefor/ResourceMix/releases/download/v1.3.1/ResourceMix-1.3.1-fabric-1.16.5.jar) |
| 1.20.1 | 17+ | [Скачать JAR](https://github.com/ImNeNefor/ResourceMix/releases/download/v1.3.1/ResourceMix-1.3.1-fabric-1.20.1.jar) |
| 1.20.4 | 17+ | [Скачать JAR](https://github.com/ImNeNefor/ResourceMix/releases/download/v1.3.1/ResourceMix-1.3.1-fabric-1.20.4.jar) |
| 1.21.4 | 21+ | [Скачать JAR](https://github.com/ImNeNefor/ResourceMix/releases/download/v1.3.1/ResourceMix-1.3.1-fabric-1.21.4.jar) |
| 26.3 | 25+ | [Скачать JAR](https://github.com/ImNeNefor/ResourceMix/releases/download/v1.3.1/ResourceMix-1.3.1-fabric-26.3.jar) |

## Как собрать свой пак

- **Добавь паки.** Если у тебя архив с подборкой, распакуй только внешний архив. Перенеси отдельные ZIP в `resourcepacks` и нажми **F5** в редакторе. Включать все паки в игре не нужно. Для первого знакомства есть 20 встроенных тем.
- **Выбери основу** вверху окна. Найди предмет слева и нажми на понравившуюся текстуру в центре. Правая кнопка мыши добавляет её в избранное.
- **Нажми «Применить».** Мод обновляет изменённые файлы в одном рабочем паке `ResourceMix-Active`. Чтобы вернуть предмету вид из основы, нажми крестик в списке «Замены» и снова примени изменения.
- **Сохрани подборку** в «Пресетах» или нажми «Экспорт ZIP», чтобы отправить готовый пак другу. Для такого ZIP другу хватит обычного Minecraft подходящей версии.

### Что делать, если пак пропал

Рабочие замены применятся. Для пропущенных предметов останется текстура из основы или игры. Если вернёшь исходный ZIP, нажми **F5** и «Применить». Если пак больше не нужен, нажми **«Убрать недоступные»**. Отменить очистку можно через **Ctrl+Z**. Если пропала сама основа, выбери новую или «Как в игре».

Причины пропусков смотри в «Мои паки» → «Отчёт экспорта». Между версиями переносятся обычные PNG, анимации и простые модели с одной текстурой. Сложные модели и CIT могут выглядеть иначе. Предмет должен существовать в целевой версии.

## Сборка

Нужны Python 3.10+, JDK 25 и интернет для первой загрузки зависимостей. Укажи путь к JDK в `JAVA_HOME`. Из корня репозитория выполни команду для нужной версии.

```sh
python build.py 1.21.11 --test
python build.py 1.16.5
python build.py 1.20.1
python build.py 1.20.4
python build.py 1.21.4
python build.py 26.3
```

Скрипт сверяет SHA-256 зависимостей, генерирует 360 иконок через [MakeThemes.java](src/test/java/studio/resourcemix/MakeThemes.java) и кладёт готовый JAR в `build`. Параметр `--test` запускает [автоматические проверки](src/test/java/studio/resourcemix/SelfTest.java). Кеш сборки находится в `.build`.

[Контрольные суммы релизных JAR](SHA256.txt) позволяют проверить скачанные файлы. У локальной сборки могут отличаться временные метки внутри архива.

Клиент проверялся на обычном Fabric в Linux. Совместимость со сторонними клиентами зависит от их поддержки модов. Шрифт Manrope распространяется по [SIL Open Font License 1.1](src/main/resources/Manrope-OFL.txt).

---

Автор проекта — [ImNeNefor](https://github.com/ImNeNefor). Для вопросов и предложений используй [Issues](https://github.com/ImNeNefor/ResourceMix/issues).

**Resource Mix — неофициальный мод для Minecraft. Проект не связан с Mojang или Microsoft и не одобрен ими.**
