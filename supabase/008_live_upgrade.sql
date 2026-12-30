-- VYRO | 008_live_upgrade.sql | البث: تصنيف ووصف وغلاف، تكبيسات محسوبة على السيرفر، إحصائيات نهاية البث
alter table public.lives
  add column if not exists description text not null default '',
  add column if not exists category text not null default 'general',
  add column if not exists cover_url text,
  add column if not exists taps bigint not null default 0,
  add column if not exists peak_viewers int not null default 0;

-- دفعات التكبيس: كل دفعة ليها رقم تسلسلي فريد، فإعادة الإرسال مبتتحسبش مرتين
create table public.live_tap_batches (
  live_id uuid not null references public.lives(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  seq bigint not null,
  n int not null,
  created_at timestamptz not null default now(),
  primary key (live_id, user_id, seq)
);
create table public.live_tap_state (
  live_id uuid not null references public.lives(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  last_at timestamptz not null,
  primary key (live_id, user_id)
);
alter table public.live_tap_batches enable row level security;
alter table public.live_tap_state enable row level security;
revoke all on public.live_tap_batches, public.live_tap_state from authenticated, anon;

create function public.live_tap(p_live uuid, p_seq bigint, p_n int) returns bigint
language plpgsql security definer set search_path = public as $$
declare uid uuid := auth.uid(); lastat timestamptz; allowed int; real_n int; total bigint;
begin
  if uid is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  if not exists (select 1 from lives where id = p_live and status = 'live') then raise exception 'live_ended'; end if;
  if p_n < 1 then return (select taps from lives where id = p_live); end if;
  select last_at into lastat from live_tap_state where live_id = p_live and user_id = uid;
  -- حد أقصى حوالي 10 تكبيسات في الثانية لكل مستخدم (ضد التلاعب)
  allowed := case when lastat is null then 12
                  else least(40, greatest(1, floor(extract(epoch from (clock_timestamp() - lastat)) * 10)::int + 2)) end;
  real_n := least(p_n, allowed);
  begin
    insert into live_tap_batches(live_id, user_id, seq, n) values (p_live, uid, p_seq, real_n);
  exception when unique_violation then
    return (select taps from lives where id = p_live);
  end;
  insert into live_tap_state(live_id, user_id, last_at) values (p_live, uid, clock_timestamp())
    on conflict (live_id, user_id) do update set last_at = excluded.last_at;
  update lives set taps = taps + real_n where id = p_live returning taps into total;
  return total;
end $$;

create or replace function public.live_heartbeat(p_id uuid) returns void language plpgsql security definer set search_path = public as $$
declare v int;
begin
  insert into live_viewers(live_id, user_id, last_seen) values (p_id, auth.uid(), now())
    on conflict (live_id, user_id) do update set last_seen = now();
  select count(*) into v from live_viewers where live_id = p_id and last_seen > now() - interval '40 seconds';
  update lives set peak_viewers = greatest(peak_viewers, v) where id = p_id;
end $$;

create function public.start_live2(p_title text, p_desc text, p_cat text, p_cover text) returns uuid
language plpgsql security definer set search_path = public as $$
declare lid uuid; uid uuid := auth.uid();
begin
  if uid is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  if public.is_minor(uid) then raise exception 'minor_not_allowed'; end if;
  if coalesce((select (value #>> '{}')::boolean from app_settings where key = 'feature_live'), true) is false then raise exception 'feature_off'; end if;
  if p_cat not in ('general','music','talk','gaming','education','sports','art') then p_cat := 'general'; end if;
  if p_cover is not null and p_cover not like '%/storage/v1/object/public/media/' || uid::text || '/%' then raise exception 'bad_cover_url'; end if;
  update lives set status = 'ended', ended_at = now() where host_id = uid and status = 'live';
  insert into lives(host_id, title, description, category, cover_url)
  values (uid, left(coalesce(p_title,''), 80), left(coalesce(p_desc,''), 300), p_cat, p_cover) returning id into lid;
  return lid;
end $$;

create function public.live_stats(p_live uuid) returns jsonb language plpgsql security definer set search_path = public as $$
declare l lives;
begin
  select * into l from lives where id = p_live;
  if not found then raise exception 'not_found'; end if;
  if l.host_id <> auth.uid() and not public.is_staff() then raise exception 'forbidden'; end if;
  return jsonb_build_object(
    'duration_s', extract(epoch from (coalesce(l.ended_at, now()) - l.started_at))::int,
    'taps', l.taps, 'peak_viewers', l.peak_viewers,
    'gifts_count', (select count(*) from gift_sends where live_id = p_live),
    'gifts_value', (select coalesce(sum(price), 0) from gift_sends where live_id = p_live),
    'comments', (select count(*) from live_comments where live_id = p_live),
    'viewers_total', (select count(*) from live_viewers where live_id = p_live));
end $$;

create or replace view public.live_rooms with (security_invoker = true) as
select l.id, l.host_id, l.title, l.status, l.started_at, p.username, p.display_name, p.avatar_url,
  (select count(*) from live_viewers v where v.live_id = l.id and v.last_seen > now() - interval '40 seconds') as viewers,
  l.description, l.category, l.cover_url, l.taps, l.peak_viewers
from lives l join profiles p on p.id = l.host_id;
grant select on public.live_rooms to authenticated;

grant execute on function public.live_tap(uuid,bigint,int) to authenticated;
grant execute on function public.start_live2(text,text,text,text) to authenticated;
grant execute on function public.live_stats(uuid) to authenticated;
