-- Daily commitment sync: one `commitment` record per day (record_id yyyyMMdd), shared by every
-- device: { "v": 1, "text", "status", "createdAtMs", ... }. See docs/CLOUD_SYNC.md.
alter table public.sync_records drop constraint sync_records_collection_check;
alter table public.sync_records
  add constraint sync_records_collection_check check (collection in ('rules', 'strict', 'commitment'));
