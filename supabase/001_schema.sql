-- VYRO | 001_schema.sql | شغّله أول واحد في Supabase > SQL Editor
create extension if not exists pgcrypto;

create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  username text unique not null check (username ~ '^[a-z0-9_.]{3,24}$'),
  display_name text not null default '',
  avatar_url text, cover_url text,
  bio text not null default '',
  verified boolean not null default false,
  banned boolean not null default false,
  is_private boolean not null default false,
  dm_policy text not null default 'everyone' check (dm_policy in ('everyone','followers','none')),
  role text not null default 'user' check (role in ('user','support','moderator','admin')),
  birth_year int,
  created_at timestamptz not null default now()
);

create table public.wallets (
  user_id uuid primary key references auth.users(id) on delete cascade,
  balance bigint not null default 0 check (balance >= 0),
  earnings bigint not null default 0 check (earnings >= 0)
);

create table public.ledger (
  id bigserial primary key,
  user_id uuid not null,
  bucket text not null check (bucket in ('coins','earnings')),
  kind text not null,
  amount bigint not null,
  balance_after bigint not null,
  idempotency_key text unique,
  ref text,
  meta jsonb not null default '{}',
  created_at timestamptz not null default now()
);
create index on public.ledger(user_id, id desc);

create table public.posts (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('video','image')),
  media_url text not null,
  caption text not null default '',
  hashtags text[] not null default '{}',
  privacy text not null default 'public' check (privacy in ('public','friends','private')),
  likes_count bigint not null default 0,
  comments_count bigint not null default 0,
  shares_count bigint not null default 0,
  saves_count bigint not null default 0,
  views_count bigint not null default 0,
  status text not null default 'active' check (status in ('active','removed')),
  created_at timestamptz not null default now()
);
create index on public.posts(created_at desc);
create index on public.posts(user_id, created_at desc);
create index on public.posts using gin(hashtags);

create table public.likes (user_id uuid references public.profiles(id) on delete cascade, post_id uuid references public.posts(id) on delete cascade, created_at timestamptz default now(), primary key(user_id, post_id));
create table public.saves (user_id uuid references public.profiles(id) on delete cascade, post_id uuid references public.posts(id) on delete cascade, created_at timestamptz default now(), primary key(user_id, post_id));
create table public.follows (follower_id uuid references public.profiles(id) on delete cascade, followee_id uuid references public.profiles(id) on delete cascade, created_at timestamptz default now(), primary key(follower_id, followee_id), check (follower_id <> followee_id));
create table public.blocks (blocker_id uuid references public.profiles(id) on delete cascade, blocked_id uuid references public.profiles(id) on delete cascade, created_at timestamptz default now(), primary key(blocker_id, blocked_id), check (blocker_id <> blocked_id));

create table public.comments (
  id uuid primary key default gen_random_uuid(),
  post_id uuid not null references public.posts(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 500),
  created_at timestamptz not null default now()
);
create index on public.comments(post_id, created_at);

create table public.messages (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null references public.profiles(id) on delete cascade,
  receiver_id uuid not null references public.profiles(id) on delete cascade,
  body text not null default '',
  image_url text,
  created_at timestamptz not null default now(),
  check (char_length(body) <= 2000 and (char_length(body) > 0 or image_url is not null))
);
create index on public.messages(sender_id, created_at desc);
create index on public.messages(receiver_id, created_at desc);

create table public.notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references public.profiles(id) on delete cascade,
  type text not null,
  actor_id uuid references public.profiles(id) on delete set null,
  ref_id text,
  body text not null default '',
  read boolean not null default false,
  created_at timestamptz not null default now()
);
create index on public.notifications(user_id, created_at desc);

create table public.reports (
  id bigserial primary key,
  reporter_id uuid not null references public.profiles(id) on delete cascade,
  target_type text not null check (target_type in ('post','user','live','comment')),
  target_id text not null,
  reason text not null,
  status text not null default 'open' check (status in ('open','resolved','dismissed')),
  created_at timestamptz not null default now()
);

create table public.gifts (id serial primary key, name text not null, emoji text not null, price int not null check (price > 0), active boolean not null default true);
create table public.coin_packages (id serial primary key, name text not null, coins int not null check (coins > 0), price_egp numeric(10,2) not null, active boolean not null default true);

create table public.topup_requests (
  id bigserial primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  package_id int references public.coin_packages(id),
  coins int not null,
  price_egp numeric(10,2) not null,
  reference text unique not null,
  status text not null default 'pending' check (status in ('pending','approved','rejected')),
  note text,
  reviewed_by uuid,
  created_at timestamptz not null default now(),
  reviewed_at timestamptz
);

create table public.lives (
  id uuid primary key default gen_random_uuid(),
  host_id uuid not null references public.profiles(id) on delete cascade,
  title text not null default '',
  status text not null default 'live' check (status in ('live','ended')),
  started_at timestamptz not null default now(),
  ended_at timestamptz
);
create index on public.lives(status, started_at desc);
create table public.live_viewers (live_id uuid references public.lives(id) on delete cascade, user_id uuid references public.profiles(id) on delete cascade, last_seen timestamptz not null default now(), primary key(live_id, user_id));
create table public.live_comments (
  id uuid primary key default gen_random_uuid(),
  live_id uuid not null references public.lives(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  body text not null check (char_length(body) between 1 and 300),
  created_at timestamptz not null default now()
);
create index on public.live_comments(live_id, created_at);

create table public.gift_sends (
  id uuid primary key default gen_random_uuid(),
  sender_id uuid not null references public.profiles(id) on delete cascade,
  receiver_id uuid not null references public.profiles(id) on delete cascade,
  gift_id int not null references public.gifts(id),
  post_id uuid references public.posts(id) on delete set null,
  live_id uuid references public.lives(id) on delete set null,
  price int not null,
  created_at timestamptz not null default now()
);
create index on public.gift_sends(live_id, created_at);

create table public.app_settings (key text primary key, value jsonb not null);
create table public.audit_log (id bigserial primary key, actor_id uuid, action text not null, target text, meta jsonb not null default '{}', created_at timestamptz not null default now());

-- سجل مالي غير قابل للتعديل أو الحذف
create function public.ledger_immutable() returns trigger language plpgsql as $$ begin raise exception 'ledger is immutable'; end $$;
create trigger ledger_no_update before update or delete on public.ledger for each row execute function public.ledger_immutable();

-- إنشاء بروفايل ومحفظة تلقائيًا عند التسجيل
create function public.handle_new_user() returns trigger language plpgsql security definer set search_path = public as $$
declare uname text;
begin
  uname := lower(coalesce(new.raw_user_meta_data->>'username',''));
  if uname !~ '^[a-z0-9_.]{3,24}$' or exists (select 1 from profiles where username = uname) then
    uname := 'user' || substr(replace(new.id::text,'-',''),1,10);
  end if;
  insert into profiles(id, username, display_name, birth_year)
  values (new.id, uname, coalesce(nullif(new.raw_user_meta_data->>'display_name',''), uname), nullif(new.raw_user_meta_data->>'birth_year','')::int);
  insert into wallets(user_id) values (new.id);
  return new;
end $$;
create trigger on_auth_user_created after insert on auth.users for each row execute function public.handle_new_user();

-- عدّادات
create function public.bump_counter() returns trigger language plpgsql security definer set search_path = public as $$
declare d int := case when tg_op = 'INSERT' then 1 else -1 end; pid uuid; col text;
begin
  if tg_table_name = 'likes' then col := 'likes_count';
  elsif tg_table_name = 'saves' then col := 'saves_count';
  else col := 'comments_count'; end if;
  pid := case when tg_op = 'INSERT' then new.post_id else old.post_id end;
  execute format('update posts set %I = greatest(%I + $1, 0) where id = $2', col, col) using d, pid;
  return null;
end $$;
create trigger likes_cnt after insert or delete on public.likes for each row execute function public.bump_counter();
create trigger saves_cnt after insert or delete on public.saves for each row execute function public.bump_counter();
create trigger comments_cnt after insert or delete on public.comments for each row execute function public.bump_counter();

-- إشعارات تلقائية
create function public.notify_event() returns trigger language plpgsql security definer set search_path = public as $$
declare owner uuid;
begin
  if tg_table_name = 'likes' then
    select user_id into owner from posts where id = new.post_id;
    if owner <> new.user_id then insert into notifications(user_id,type,actor_id,ref_id,body) values (owner,'like',new.user_id,new.post_id::text,'أعجبه منشورك'); end if;
  elsif tg_table_name = 'comments' then
    select user_id into owner from posts where id = new.post_id;
    if owner <> new.user_id then insert into notifications(user_id,type,actor_id,ref_id,body) values (owner,'comment',new.user_id,new.post_id::text,left(new.body,80)); end if;
  elsif tg_table_name = 'follows' then
    insert into notifications(user_id,type,actor_id,ref_id,body) values (new.followee_id,'follow',new.follower_id,null,'بدأ بمتابعتك');
  elsif tg_table_name = 'gift_sends' then
    insert into notifications(user_id,type,actor_id,ref_id,body) values (new.receiver_id,'gift',new.sender_id,new.id::text,'أرسل لك هدية');
  end if;
  return null;
end $$;
create trigger n_like after insert on public.likes for each row execute function public.notify_event();
create trigger n_comment after insert on public.comments for each row execute function public.notify_event();
create trigger n_follow after insert on public.follows for each row execute function public.notify_event();
create trigger n_gift after insert on public.gift_sends for each row execute function public.notify_event();
