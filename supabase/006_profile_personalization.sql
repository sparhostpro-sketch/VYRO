-- VYRO | 006_profile_personalization.sql | المرحلة 1+2: تخصيص البروفايل، التثبيت، المعرض، المستويات، الإنجازات، الحضور، إحصائيات المبدع
-- متوافق مع القديم: بيضيف جداول ودوال جديدة بس، ومبيمسحش حاجة.

-- ===== الحضور (آخر ظهور) =====
create table if not exists public.presence (user_id uuid primary key references public.profiles(id) on delete cascade, last_seen timestamptz not null default now());
alter table public.presence enable row level security;
create policy pr_sel on public.presence for select to authenticated using (user_id = auth.uid() or public.is_staff());
revoke insert, update, delete on public.presence from authenticated, anon;

create function public.touch_presence() returns void language sql security definer set search_path = public as $$
  insert into presence(user_id, last_seen) values (auth.uid(), now())
  on conflict (user_id) do update set last_seen = now()
  where auth.uid() is not null;
$$;

-- ===== تفضيلات البروفايل (كلها بتتحفظ على السيرفر) =====
create table public.profile_prefs (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  accent text not null default '#8B3DFF' check (accent ~ '^#[0-9A-Fa-f]{6}$'),
  bg_style text not null default 'gradient' check (bg_style in ('gradient','solid','dark')),
  layout text not null default 'grid' check (layout in ('grid','list')),
  cover_kind text not null default 'image' check (cover_kind in ('image','gif','video')),
  cover_media_url text,
  show_online boolean not null default true,
  show_last_seen boolean not null default true,
  show_pins boolean not null default true,
  show_gallery boolean not null default true,
  show_level boolean not null default true,
  show_achievements boolean not null default true,
  updated_at timestamptz not null default now()
);
alter table public.profile_prefs enable row level security;
create policy pp_sel on public.profile_prefs for select to authenticated using (user_id = auth.uid() or public.is_staff());
revoke insert, update, delete on public.profile_prefs from authenticated, anon;

create function public.save_profile_prefs(
  p_accent text, p_bg text, p_layout text, p_cover_kind text, p_cover_url text,
  p_show_online boolean, p_show_last_seen boolean, p_show_pins boolean, p_show_gallery boolean, p_show_level boolean, p_show_achievements boolean
) returns void language plpgsql security definer set search_path = public as $$
declare uid uuid := auth.uid();
begin
  if uid is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  -- رابط الغلاف لازم يكون جوه فولدر المستخدم نفسه
  if p_cover_url is not null and p_cover_url not like '%/storage/v1/object/public/media/' || uid::text || '/%' then
    raise exception 'bad_cover_url';
  end if;
  insert into profile_prefs(user_id, accent, bg_style, layout, cover_kind, cover_media_url, show_online, show_last_seen, show_pins, show_gallery, show_level, show_achievements, updated_at)
  values (uid, p_accent, p_bg, p_layout, p_cover_kind, p_cover_url, p_show_online, p_show_last_seen, p_show_pins, p_show_gallery, p_show_level, p_show_achievements, now())
  on conflict (user_id) do update set accent = excluded.accent, bg_style = excluded.bg_style, layout = excluded.layout,
    cover_kind = excluded.cover_kind, cover_media_url = excluded.cover_media_url, show_online = excluded.show_online,
    show_last_seen = excluded.show_last_seen, show_pins = excluded.show_pins, show_gallery = excluded.show_gallery,
    show_level = excluded.show_level, show_achievements = excluded.show_achievements, updated_at = now();
end $$;

-- ===== تثبيت المنشورات (3 كحد أقصى، بيتفرض على السيرفر) =====
create table public.pinned_posts (
  user_id uuid not null references public.profiles(id) on delete cascade,
  post_id uuid not null references public.posts(id) on delete cascade,
  position smallint not null check (position between 1 and 3),
  created_at timestamptz not null default now(),
  primary key (user_id, post_id),
  unique (user_id, position)
);
alter table public.pinned_posts enable row level security;
create policy pn_sel on public.pinned_posts for select to authenticated using (user_id = auth.uid() or public.is_staff());
revoke insert, update, delete on public.pinned_posts from authenticated, anon;

create function public.pin_post(p_post uuid) returns void language plpgsql security definer set search_path = public as $$
declare pos smallint;
begin
  if auth.uid() is null or not public.not_banned() then raise exception 'not_allowed'; end if;
  if not exists (select 1 from posts where id = p_post and user_id = auth.uid() and status = 'active') then raise exception 'not_your_post'; end if;
  select min(g) into pos from generate_series(1,3) g where g not in (select position from pinned_posts where user_id = auth.uid());
  if pos is null then raise exception 'max_pins'; end if;
  insert into pinned_posts(user_id, post_id, position) values (auth.uid(), p_post, pos) on conflict do nothing;
end $$;
create function public.unpin_post(p_post uuid) returns void language sql security definer set search_path = public as $$
  delete from pinned_posts where user_id = auth.uid() and post_id = p_post;
$$;

-- ===== معرض الصور المستقل =====
create table public.gallery_photos (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  url text not null,
  caption text not null default '' check (char_length(caption) <= 200),
  created_at timestamptz not null default now()
);
create index on public.gallery_photos(user_id, created_at desc);
alter table public.gallery_photos enable row level security;

create function public.gallery_limit() returns trigger language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from gallery_photos where user_id = new.user_id) >= 200 then raise exception 'gallery_full'; end if;
  return new;
end $$;
create trigger gallery_cap before insert on public.gallery_photos for each row execute function public.gallery_limit();

create policy gp_sel on public.gallery_photos for select to authenticated using (
  user_id = auth.uid() or public.is_staff() or (
    coalesce((select pf.show_gallery from profile_prefs pf where pf.user_id = gallery_photos.user_id), true)
    and not exists (select 1 from blocks b where (b.blocker_id = gallery_photos.user_id and b.blocked_id = auth.uid()) or (b.blocker_id = auth.uid() and b.blocked_id = gallery_photos.user_id))
    and (not (select pr.is_private from profiles pr where pr.id = gallery_photos.user_id)
         or exists (select 1 from follows f where f.follower_id = auth.uid() and f.followee_id = gallery_photos.user_id))));
create policy gp_ins on public.gallery_photos for insert to authenticated with check (
  user_id = auth.uid() and public.not_banned() and url like '%/storage/v1/object/public/media/' || auth.uid()::text || '/%');
create policy gp_del on public.gallery_photos for delete to authenticated using (user_id = auth.uid() or public.has_role('admin','moderator'));
revoke insert, update on public.gallery_photos from authenticated, anon;
grant insert (user_id, url, caption) on public.gallery_photos to authenticated;

-- ===== الخبرة والمستويات (السيرفر بس هو اللي بيحسبها) =====
create table public.user_xp (user_id uuid primary key references public.profiles(id) on delete cascade, xp bigint not null default 0 check (xp >= 0));
create table public.xp_events (
  id bigserial primary key, user_id uuid not null, reason text not null, ref text not null, amount int not null,
  created_at timestamptz not null default now(), unique (user_id, reason, ref)
);
alter table public.user_xp enable row level security;
alter table public.xp_events enable row level security;
create policy xp_sel on public.user_xp for select to authenticated using (user_id = auth.uid() or public.is_staff());
create policy xe_sel on public.xp_events for select to authenticated using (user_id = auth.uid() or public.is_staff());
revoke insert, update, delete on public.user_xp, public.xp_events from authenticated, anon;

create function public.xp_level(x bigint) returns int language sql immutable as $$ select floor(sqrt(x / 100.0))::int + 1 $$;

create table public.achievements (
  id text primary key, title text not null, description text not null default '', icon text not null default '🏅',
  xp_reward int not null default 0, admin_only boolean not null default false
);
create table public.user_achievements (
  user_id uuid not null references public.profiles(id) on delete cascade,
  achievement_id text not null references public.achievements(id) on delete cascade,
  earned_at timestamptz not null default now(),
  primary key (user_id, achievement_id)
);
alter table public.achievements enable row level security;
alter table public.user_achievements enable row level security;
create policy ac_sel on public.achievements for select to authenticated using (true);
create policy ua_sel on public.user_achievements for select to authenticated using (user_id = auth.uid() or public.is_staff());
revoke insert, update, delete on public.achievements, public.user_achievements from authenticated, anon;

insert into public.achievements(id, title, description, icon, xp_reward, admin_only) values
  ('first_post', 'أول منشور', 'نشرت أول منشور ليك', '🎬', 20, false),
  ('posts_10', '10 منشورات', 'وصلت لـ 10 منشورات', '📸', 50, false),
  ('followers_10', '10 متابعين', 'وصلت لـ 10 متابعين', '👥', 40, false),
  ('followers_100', '100 متابع', 'وصلت لـ 100 متابع', '🌟', 150, false),
  ('level_5', 'المستوى 5', 'وصلت للمستوى الخامس', '🚀', 0, false),
  ('early_adopter', 'مستخدم مبكر', 'من أول مستخدمين VYRO', '👑', 0, true)
on conflict (id) do nothing;

create function public.internal_check_achievements(p_user uuid) returns void language plpgsql security definer set search_path = public as $$
declare np int; nf int; lv int; a record;
begin
  select count(*) into np from posts where user_id = p_user and status = 'active';
  select count(*) into nf from follows where followee_id = p_user;
  select public.xp_level(coalesce((select xp from user_xp where user_id = p_user), 0)) into lv;
  for a in select id from achievements where not admin_only and id not in (select achievement_id from user_achievements where user_id = p_user) loop
    if (a.id = 'first_post' and np >= 1) or (a.id = 'posts_10' and np >= 10) or (a.id = 'followers_10' and nf >= 10)
       or (a.id = 'followers_100' and nf >= 100) or (a.id = 'level_5' and lv >= 5) then
      insert into user_achievements(user_id, achievement_id) values (p_user, a.id) on conflict do nothing;
      if (select xp_reward from achievements where id = a.id) > 0 then
        perform public.internal_add_xp(p_user, (select xp_reward from achievements where id = a.id), 'achievement', a.id, false);
      end if;
    end if;
  end loop;
end $$;

create function public.internal_add_xp(p_user uuid, p_amount int, p_reason text, p_ref text, p_check boolean default true) returns void
language plpgsql security definer set search_path = public as $$
declare ins int;
begin
  insert into xp_events(user_id, reason, ref, amount) values (p_user, p_reason, p_ref, p_amount) on conflict do nothing;
  get diagnostics ins = row_count;
  if ins = 0 then return; end if;
  insert into user_xp(user_id, xp) values (p_user, p_amount) on conflict (user_id) do update set xp = user_xp.xp + p_amount;
  if p_check then perform public.internal_check_achievements(p_user); end if;
end $$;

create function public.xp_triggers() returns trigger language plpgsql security definer set search_path = public as $$
declare owner uuid;
begin
  if tg_table_name = 'posts' then
    perform public.internal_add_xp(new.user_id, 20, 'post', new.id::text);
  elsif tg_table_name = 'comments' then
    perform public.internal_add_xp(new.user_id, 3, 'comment', new.id::text);
  elsif tg_table_name = 'follows' then
    perform public.internal_add_xp(new.followee_id, 5, 'follower', new.follower_id::text || ':' || new.followee_id::text);
  elsif tg_table_name = 'likes' then
    select user_id into owner from posts where id = new.post_id;
    if owner is not null and owner <> new.user_id then
      perform public.internal_add_xp(owner, 1, 'like', new.post_id::text || ':' || new.user_id::text);
    end if;
  end if;
  return null;
end $$;
create trigger xp_post after insert on public.posts for each row execute function public.xp_triggers();
create trigger xp_comment after insert on public.comments for each row execute function public.xp_triggers();
create trigger xp_follow after insert on public.follows for each row execute function public.xp_triggers();
create trigger xp_like after insert on public.likes for each row execute function public.xp_triggers();

revoke execute on function public.internal_add_xp(uuid,int,text,text,boolean) from public, anon, authenticated;
revoke execute on function public.internal_check_achievements(uuid) from public, anon, authenticated;

create function public.admin_grant_achievement(p_user uuid, p_ach text) returns void language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'forbidden'; end if;
  insert into user_achievements(user_id, achievement_id) values (p_user, p_ach) on conflict do nothing;
  perform public.internal_audit('grant_achievement', p_user::text, jsonb_build_object('achievement', p_ach));
end $$;

-- ===== بيانات البروفايل الموسّعة مع احترام الخصوصية =====
create function public.get_profile_extras(p_user uuid) returns jsonb language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); self boolean := (p_user = auth.uid()); pf profile_prefs; xp bigint; lv int; ls timestamptz; res jsonb;
begin
  if me is null then raise exception 'not_allowed'; end if;
  if not self and exists (select 1 from blocks b where (b.blocker_id = p_user and b.blocked_id = me) or (b.blocker_id = me and b.blocked_id = p_user)) then
    return jsonb_build_object('blocked', true);
  end if;
  select * into pf from profile_prefs where user_id = p_user;
  if not found then pf.accent := '#8B3DFF'; pf.bg_style := 'gradient'; pf.layout := 'grid'; pf.cover_kind := 'image';
    pf.show_online := true; pf.show_last_seen := true; pf.show_pins := true; pf.show_gallery := true; pf.show_level := true; pf.show_achievements := true; end if;
  xp := coalesce((select u.xp from user_xp u where u.user_id = p_user), 0);
  lv := public.xp_level(xp);
  select last_seen into ls from presence where user_id = p_user;
  res := jsonb_build_object(
    'prefs', jsonb_build_object('accent', pf.accent, 'bg_style', pf.bg_style, 'layout', pf.layout, 'cover_kind', pf.cover_kind, 'cover_media_url', pf.cover_media_url,
      'show_online', pf.show_online, 'show_last_seen', pf.show_last_seen, 'show_pins', pf.show_pins, 'show_gallery', pf.show_gallery,
      'show_level', pf.show_level, 'show_achievements', pf.show_achievements),
    'gallery_count', (select count(*) from gallery_photos where user_id = p_user),
    'online', (self or pf.show_online) and ls is not null and ls > now() - interval '2 minutes',
    'last_seen', case when self or pf.show_last_seen then ls else null end
  );
  if self or pf.show_level then
    res := res || jsonb_build_object('level', jsonb_build_object('xp', xp, 'level', lv, 'level_start', 100 * (lv - 1) * (lv - 1), 'next_xp', 100 * lv * lv));
  end if;
  if self or pf.show_achievements then
    res := res || jsonb_build_object('achievements', coalesce((
      select jsonb_agg(jsonb_build_object('id', a.id, 'title', a.title, 'description', a.description, 'icon', a.icon) order by ua.earned_at)
      from user_achievements ua join achievements a on a.id = ua.achievement_id where ua.user_id = p_user), '[]'::jsonb));
  end if;
  if self or pf.show_pins then
    res := res || jsonb_build_object('pins', coalesce((
      select jsonb_agg(pp.post_id order by pp.position) from pinned_posts pp join posts po on po.id = pp.post_id and po.status = 'active' where pp.user_id = p_user), '[]'::jsonb));
  end if;
  return res;
end $$;

-- ===== إحصائيات المبدع (محسوبة على السيرفر، لصاحب الحساب بس) =====
create function public.my_creator_stats() returns jsonb language plpgsql security definer set search_path = public as $$
declare me uuid := auth.uid(); res jsonb;
begin
  if me is null then raise exception 'not_allowed'; end if;
  select jsonb_build_object(
    'posts', count(*), 'views', coalesce(sum(views_count), 0), 'likes', coalesce(sum(likes_count), 0),
    'comments', coalesce(sum(comments_count), 0), 'shares', coalesce(sum(shares_count), 0), 'saves', coalesce(sum(saves_count), 0),
    'posts_7d', count(*) filter (where created_at > now() - interval '7 days')
  ) into res from posts where user_id = me and status = 'active';
  res := res || jsonb_build_object(
    'followers', (select count(*) from follows where followee_id = me),
    'following', (select count(*) from follows where follower_id = me),
    'followers_7d', (select count(*) from follows where followee_id = me and created_at > now() - interval '7 days'),
    'gifts_received', (select count(*) from gift_sends where receiver_id = me),
    'top_posts', coalesce((select jsonb_agg(jsonb_build_object('id', t.id, 'caption', left(t.caption, 40), 'views', t.views_count, 'likes', t.likes_count))
       from (select id, caption, views_count, likes_count from posts where user_id = me and status = 'active' order by views_count desc limit 5) t), '[]'::jsonb));
  res := res || jsonb_build_object('engagement_rate',
    round(((res->>'likes')::numeric + (res->>'comments')::numeric + (res->>'shares')::numeric) / greatest((res->>'views')::numeric, 1) * 100, 2));
  return res;
end $$;

grant execute on function public.touch_presence() to authenticated;
grant execute on function public.save_profile_prefs(text,text,text,text,text,boolean,boolean,boolean,boolean,boolean,boolean) to authenticated;
grant execute on function public.pin_post(uuid) to authenticated;
grant execute on function public.unpin_post(uuid) to authenticated;
grant execute on function public.admin_grant_achievement(uuid,text) to authenticated;
grant execute on function public.get_profile_extras(uuid) to authenticated;
grant execute on function public.my_creator_stats() to authenticated;
