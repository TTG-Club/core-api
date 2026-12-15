-- Ссылка на основу — внешний ключ на ту же таблицу:
--  * ON UPDATE CASCADE — смена адреса основы (в том числе при смене акронима источника)
--    переносит ссылки версий одним UPDATE, как у остальных связей каталога;
--  * проверка отложена до конца транзакции: смена адреса в форме пересоздаёт запись
--    (удаление и вставка), и сервис переносит версии на новый адрес уже после вставки.
--    Забытый перенос обрывает сохранение, а не отвязывает версии молча. Удаление из
--    админки только скрывает запись, связь при этом сохраняется.
-- Индекс нужен для поиска версий записи по base_url.
DO $$
DECLARE
    catalog_table text;
BEGIN
    FOREACH catalog_table IN ARRAY ARRAY['background', 'bastion_facility', 'bestiary', 'class', 'feat',
                                         'glossary', 'item', 'magic_item', 'species', 'spell']
    LOOP
        EXECUTE format('ALTER TABLE %I ADD COLUMN base_url varchar(255)', catalog_table);
        EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I FOREIGN KEY (base_url) REFERENCES %I (url) '
                           || 'ON UPDATE CASCADE DEFERRABLE INITIALLY DEFERRED',
                       catalog_table, 'fk_' || catalog_table || '_base_url', catalog_table);
        EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I CHECK (base_url <> url)',
                       catalog_table, 'ck_' || catalog_table || '_base_url_not_self');
        EXECUTE format('CREATE INDEX %I ON %I (base_url)', catalog_table || '_base_url_index', catalog_table);
    END LOOP;
END
$$;
