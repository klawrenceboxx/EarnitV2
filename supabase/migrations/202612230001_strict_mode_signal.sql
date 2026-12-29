-- Strict Mode sync: each phone publishes one `strict` record ({ "protecting": bool, "v": 1 },
-- record_id "android:<device id>") and the Chrome extension mirrors it. See docs/CLOUD_SYNC.md.
alter table public.sync_records drop constraint sync_records_collection_check;
alter table public.sync_records
  add constraint sync_records_collection_check check (collection in ('rules', 'strict'));
