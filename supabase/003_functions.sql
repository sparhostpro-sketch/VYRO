-- VYRO | 003_functions.sql | عمليات العملات الذرية + دوال الإدارة
create function public.internal_audit(p_action text, p_target text, p_meta jsonb) returns void language sql security definer set search_path = public as $$
  insert into audit_log(actor_id, action, target, meta) values (auth.uid(), p_action, p_target, coalesce(p_meta,'{}'));
$$;

-- الدالة الوحيدة اللي بتغيّر الأرصدة، وكل تغيير بيتسجل في الـ ledger
create function public.internal_wallet_apply(p_user uuid, p_bucket text, p_delta bigint, p_kind text, p_key text, p_ref text, p_meta jsonb) returns bigint
language plpgsql security definer set search_path = public as $$
declare cur bigint;
begin
  insert into wallets(user_id) values (p_user) on conflict do nothing;
  if p_bucket = 'coins' then
    update wallets set balance = balance + p_delta where user_id = p_user returning balance into cur;
  else
    update wallets set earnings = earnings + p_delta where user_id = p_user returning earnings into cur;
  end if;
  insert into ledger(user_id, bucket, kind, amount, balance_after, idempotency_key, ref, meta)
  values (p_user, p_bucket, p_kind, p_delta, cur, p_key, p_ref, coalesce(p_meta,'{}'));
  return cur;
end $$;
revoke execute on function public.internal_wallet_apply(uuid,text,bigint,text,text,text,jsonb) from public, anon, authenticated;
revoke execute on function public.internal_audit(text,text,jsonb) from public, anon, authenticated;

create function public.send_gift(p_receiver uuid, p_gift int, p_post uuid, p_live uuid, p_key text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare g gifts; b bigint; share numeric; earn bigint; sid uuid := auth.uid();
begin
  if sid is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  if public.is_minor(sid) then raise exception 'minor_not_allowed'; end if;
  if p_receiver = sid then raise exception 'self_gift'; end if;
  if p_key is null or length(p_key) < 8 then raise exception 'bad_key'; end if;
  if exists (select 1 from ledger where idempotency_key = 'gift:' || p_key || ':d') then
    return jsonb_build_object('duplicate', true);
  end if;
  select * into g from gifts where id = p_gift and active;
  if not found then raise exception 'gift_not_found'; end if;
  select balance into b from wallets where user_id = sid for update;
  if b is null or b < g.price then raise exception 'insufficient_balance'; end if;
  share := coalesce((select (value #>> '{}')::numeric from app_settings where key = 'creator_share'), 0.7);
  earn := floor(g.price * share);
  perform internal_wallet_apply(sid, 'coins', -g.price, 'gift_sent', 'gift:' || p_key || ':d', p_gift::text, jsonb_build_object('to', p_receiver));
  perform internal_wallet_apply(p_receiver, 'earnings', earn, 'gift_received', 'gift:' || p_key || ':c', p_gift::text, jsonb_build_object('from', sid));
  insert into gift_sends(sender_id, receiver_id, gift_id, post_id, live_id, price) values (sid, p_receiver, p_gift, p_post, p_live, g.price);
  return jsonb_build_object('balance', b - g.price);
end $$;

create function public.request_topup(p_package int) returns jsonb language plpgsql security definer set search_path = public as $$
declare pk coin_packages; ref text;
begin
  if auth.uid() is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  if public.is_minor(auth.uid()) then raise exception 'minor_not_allowed'; end if;
  if (select count(*) from topup_requests where user_id = auth.uid() and status = 'pending') >= 3 then raise exception 'too_many_pending'; end if;
  select * into pk from coin_packages where id = p_package and active;
  if not found then raise exception 'package_not_found'; end if;
  ref := 'VY-' || upper(substr(md5(random()::text || clock_timestamp()::text), 1, 8));
  insert into topup_requests(user_id, package_id, coins, price_egp, reference) values (auth.uid(), pk.id, pk.coins, pk.price_egp, ref);
  return jsonb_build_object('reference', ref, 'coins', pk.coins, 'price_egp', pk.price_egp);
end $$;

create function public.review_topup(p_id bigint, p_approve boolean, p_note text) returns void language plpgsql security definer set search_path = public as $$
declare r topup_requests;
begin
  if not public.has_role('admin','support') then raise exception 'forbidden'; end if;
  select * into r from topup_requests where id = p_id for update;
  if not found or r.status <> 'pending' then raise exception 'not_pending'; end if;
  update topup_requests set status = case when p_approve then 'approved' else 'rejected' end, note = p_note, reviewed_by = auth.uid(), reviewed_at = now() where id = p_id;
  if p_approve then
    perform internal_wallet_apply(r.user_id, 'coins', r.coins, 'topup', 'topup:' || p_id, r.reference, jsonb_build_object('package', r.package_id));
  end if;
  perform internal_audit(case when p_approve then 'topup_approve' else 'topup_reject' end, p_id::text, jsonb_build_object('user', r.user_id, 'coins', r.coins));
end $$;

-- البث
create function public.start_live(p_title text) returns uuid language plpgsql security definer set search_path = public as $$
declare lid uuid;
begin
  if auth.uid() is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  if public.is_minor(auth.uid()) then raise exception 'minor_not_allowed'; end if;
  if coalesce((select (value #>> '{}')::boolean from app_settings where key = 'feature_live'), true) is false then raise exception 'feature_off'; end if;
  update lives set status = 'ended', ended_at = now() where host_id = auth.uid() and status = 'live';
  insert into lives(host_id, title) values (auth.uid(), left(coalesce(p_title,''), 80)) returning id into lid;
  return lid;
end $$;
create function public.end_live(p_id uuid) returns void language plpgsql security definer set search_path = public as $$
begin
  update lives set status = 'ended', ended_at = now() where id = p_id and status = 'live' and (host_id = auth.uid() or public.has_role('admin','moderator'));
  if public.has_role('admin','moderator') and not exists (select 1 from lives where id = p_id and host_id = auth.uid()) then
    perform internal_audit('end_live', p_id::text, '{}');
  end if;
end $$;
create function public.live_heartbeat(p_id uuid) returns void language sql security definer set search_path = public as $$
  insert into live_viewers(live_id, user_id, last_seen) values (p_id, auth.uid(), now())
  on conflict (live_id, user_id) do update set last_seen = now();
$$;

-- مشاهدات ومشاركات
create function public.bump_view(p_id uuid) returns void language sql security definer set search_path = public as $$ update posts set views_count = views_count + 1 where id = p_id and status = 'active'; $$;
create function public.bump_share(p_id uuid) returns void language sql security definer set search_path = public as $$ update posts set shares_count = shares_count + 1 where id = p_id and status = 'active'; $$;

-- حساب المستخدم
create function public.delete_my_account() returns void language plpgsql security definer set search_path = public, auth as $$
begin
  if auth.uid() is null then raise exception 'not_allowed'; end if;
  delete from auth.users where id = auth.uid();
end $$;
create function public.export_my_data() returns jsonb language sql security definer set search_path = public as $$
  select jsonb_build_object(
    'profile', (select to_jsonb(p) - 'role' from profiles p where id = auth.uid()),
    'posts', coalesce((select jsonb_agg(to_jsonb(x)) from posts x where user_id = auth.uid()), '[]'),
    'comments', coalesce((select jsonb_agg(to_jsonb(c)) from comments c where user_id = auth.uid()), '[]'),
    'messages', coalesce((select jsonb_agg(to_jsonb(m)) from messages m where sender_id = auth.uid() or receiver_id = auth.uid()), '[]'),
    'followers', (select count(*) from follows where followee_id = auth.uid()),
    'following', (select count(*) from follows where follower_id = auth.uid()),
    'wallet', (select to_jsonb(w) from wallets w where user_id = auth.uid()),
    'ledger', coalesce((select jsonb_agg(to_jsonb(l)) from ledger l where user_id = auth.uid()), '[]'))
$$;

-- دوال الإدارة
create function public.admin_stats() returns jsonb language plpgsql security definer set search_path = public as $$
begin
  if not public.is_staff() then raise exception 'forbidden'; end if;
  return jsonb_build_object(
    'users', (select count(*) from profiles),
    'users_today', (select count(*) from profiles where created_at > now() - interval '1 day'),
    'posts', (select count(*) from posts where status = 'active'),
    'lives_now', (select count(*) from lives where status = 'live'),
    'pending_topups', (select count(*) from topup_requests where status = 'pending'),
    'open_reports', (select count(*) from reports where status = 'open'),
    'coins_in_wallets', (select coalesce(sum(balance),0) from wallets),
    'gifts_sent', (select count(*) from gift_sends));
end $$;
create function public.admin_update_profile(p_id uuid, p_banned boolean, p_verified boolean, p_role text) returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_role('admin','moderator') then raise exception 'forbidden'; end if;
  if p_role is distinct from (select role from profiles where id = p_id) and not public.is_admin() then raise exception 'only_admin_changes_roles'; end if;
  if p_id = auth.uid() and (p_banned or p_role <> 'admin') and public.is_admin() then raise exception 'cannot_demote_self'; end if;
  update profiles set banned = p_banned, verified = p_verified, role = p_role where id = p_id;
  perform internal_audit('update_profile', p_id::text, jsonb_build_object('banned', p_banned, 'verified', p_verified, 'role', p_role));
end $$;
create function public.admin_remove_post(p_id uuid, p_restore boolean default false) returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.has_role('admin','moderator') then raise exception 'forbidden'; end if;
  update posts set status = case when p_restore then 'active' else 'removed' end where id = p_id;
  perform internal_audit(case when p_restore then 'restore_post' else 'remove_post' end, p_id::text, '{}');
end $$;
create function public.admin_resolve_report(p_id bigint, p_status text) returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_staff() then raise exception 'forbidden'; end if;
  update reports set status = p_status where id = p_id;
  perform internal_audit('report_' || p_status, p_id::text, '{}');
end $$;
create function public.admin_broadcast(p_body text) returns integer language plpgsql security definer set search_path = public as $$
declare n int;
begin
  if not public.is_admin() then raise exception 'forbidden'; end if;
  insert into notifications(user_id, type, body) select id, 'system', left(p_body, 200) from profiles where not banned;
  get diagnostics n = row_count;
  perform internal_audit('broadcast', null, jsonb_build_object('body', p_body, 'count', n));
  return n;
end $$;
create function public.admin_set_setting(p_key text, p_value jsonb) returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'forbidden'; end if;
  insert into app_settings(key, value) values (p_key, p_value) on conflict (key) do update set value = excluded.value;
  perform internal_audit('setting', p_key, jsonb_build_object('value', p_value));
end $$;
create function public.admin_adjust_coins(p_user uuid, p_amount bigint, p_reason text, p_key text) returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'forbidden'; end if;
  if coalesce(p_reason,'') = '' or coalesce(p_key,'') = '' then raise exception 'reason_and_key_required'; end if;
  perform internal_wallet_apply(p_user, 'coins', p_amount, 'admin_adjust', 'adj:' || p_key, p_reason, jsonb_build_object('by', auth.uid()));
  perform internal_audit('adjust_coins', p_user::text, jsonb_build_object('amount', p_amount, 'reason', p_reason));
end $$;

grant execute on all functions in schema public to authenticated;
revoke execute on function public.internal_wallet_apply(uuid,text,bigint,text,text,text,jsonb) from authenticated;
revoke execute on function public.internal_audit(text,text,jsonb) from authenticated;
