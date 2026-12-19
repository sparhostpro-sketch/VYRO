-- VYRO | 004_storage_seed.sql | التخزين + بيانات البداية (هدايا وباقات وإعدادات حقيقية للتشغيل)
insert into storage.buckets (id, name, public, file_size_limit)
values ('media', 'media', true, 52428800) on conflict (id) do nothing;

create policy "media_read" on storage.objects for select to public using (bucket_id = 'media');
create policy "media_insert_own" on storage.objects for insert to authenticated
  with check (bucket_id = 'media' and (storage.foldername(name))[1] = auth.uid()::text);
create policy "media_delete_own" on storage.objects for delete to authenticated
  using (bucket_id = 'media' and (storage.foldername(name))[1] = auth.uid()::text);

insert into public.gifts(name, emoji, price) values
  ('وردة','🌹',10), ('قلب','❤️',20), ('تاج','👑',100), ('صاروخ','🚀',250), ('أسد','🦁',500), ('قصر','🏰',1000);

insert into public.coin_packages(name, coins, price_egp) values
  ('باقة صغيرة', 100, 10), ('باقة متوسطة', 550, 50), ('باقة كبيرة', 1200, 100), ('باقة ضخمة', 6500, 500);

insert into public.app_settings(key, value) values
  ('maintenance', 'false'),
  ('feature_live', 'true'),
  ('feature_gifts', 'true'),
  ('feature_uploads', 'true'),
  ('creator_share', '0.7'),
  ('topup_instructions', '"حوّل المبلغ على الرقم اللي هتحدده الإدارة، وابعت الرقم المرجعي في رسالة الدفع."')
on conflict (key) do nothing;

-- بعد ما تسجّل حسابك في التطبيق، شغّل السطر ده بإيميلك عشان تبقى أدمن:
-- update public.profiles set role = 'admin' where id = (select id from auth.users where email = 'ضع-إيميلك-هنا');
