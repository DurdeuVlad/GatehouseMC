import sys; sys.path[:0]=['/tmp/promo/lib','/tmp/promo/gatehouse']
from render import *; from brand import BRAND
C='/tmp/promo/gatehouse/crops/'; R='/home/user/GatehouseMC/docs/promo/capture/raw/'
TOWER='/tmp/promo/gatehouse/tower.png'
F=lambda *a,**k: feature_card(BRAND,*a,**k)

def title():
    W,H=1920,1080
    css=f""".hero{{position:absolute;right:0;top:0;width:820px;height:100%;background:url({uri(TOWER)}) center/cover;-webkit-mask-image:linear-gradient(90deg,transparent 0,#000 40%)}}
    .wrap{{position:absolute;left:100px;top:0;bottom:0;width:1060px;display:flex;flex-direction:column;justify-content:center}}
    .icon{{width:180px;height:180px;border-radius:24px;box-shadow:0 10px 40px rgba(0,0,0,.6);margin-bottom:40px}}
    .eyebrow{{font-size:28px;margin-bottom:14px}} .word{{font-size:150px}}
    .tag{{font-size:40px;line-height:1.3;margin:28px 0 36px;color:var(--fg)}} .chip{{font-size:26px;margin-bottom:12px}}
    .bar{{position:absolute;left:0;bottom:0;width:100%;height:10px;background:var(--accent)}}"""
    body=f"""<div class="hero"></div><div class="wrap"><img class="icon" src="{uri(BRAND['icon'])}">
      <div class="eyebrow">{BRAND['eyebrow']}</div><div class="word">{BRAND['name']}</div>
      <div class="tag">Whitelist requests that run themselves. Unknown players ask just by trying to join; staff approve in game, on Discord or on Telegram.</div>
      <div>{chips(BRAND)}</div></div><div class="bar"></div>"""
    return page(BRAND,body,W,H,css),W,H

S=[("1","They try to join","An unknown player connects. Vanilla's whitelist says no, as usual."),
   ("2","A request is saved","Gatehouse records one request, with no duplicates on retries."),
   ("3","Staff get notified","In the request list, and optionally on Discord and Telegram with buttons."),
   ("4","One click approves","Approval adds the name to Minecraft's own whitelist."),
   ("5","They join","The player reconnects and plays. No client mod, no sign-up form.")]
steps="".join(f'<div class="box"><div style="font-family:Space Grotesk;font-weight:700;font-size:92px;color:var(--accent);line-height:1">{a}</div><div class="bt" style="margin-top:16px;font-size:36px">{b}</div><div class="bd">{c}</div></div>' for a,b,c in S)
how=info_card(BRAND,"How it works","From “not whitelisted” to playing, without a form",f'<div class="grid" style="grid-template-columns:repeat(5,1fr)">{steps}</div>')

btn=lambda t,c,fg="#fff": f'<span style="display:inline-block;background:{c};color:{fg};font-family:Inter;font-weight:600;font-size:26px;padding:10px 26px;border-radius:8px;margin-right:12px">{t}</span>'
DS='/tmp/promo/gatehouse/crops/discord_top.png'
disc=f'''<div class="grid" style="grid-template-columns:auto 1fr;grid-template-rows:minmax(0,1fr)">
<div class="box" style="padding:0;background:#1a1a1e;display:flex;align-items:center;justify-content:center"><img src="{uri(DS)}" style="height:520px;image-rendering:auto;display:block"></div>
<div class="grid" style="grid-template-rows:repeat(4,minmax(0,1fr));gap:18px">
<div class="box" style="padding:22px 30px"><div class="bt" style="font-size:33px">Approve, Deny, Block, Undo</div><div class="bd" style="font-size:25px;margin-top:8px">Every request posts with buttons. Each click asks to Confirm, and Undo or Reopen follows.</div></div>
<div class="box" style="padding:22px 30px"><div class="bt" style="font-size:33px">Only your staff can click</div><div class="bd" style="font-size:25px;margin-top:8px">Allowed users and roles. Link admins with a one-time code from /gatehouse setup.</div></div>
<div class="box" style="padding:22px 30px"><div class="bt" style="font-size:33px">Discord, Telegram, or both</div><div class="bd" style="font-size:25px;margin-top:8px">Primary with fallback, or post to both. The first decision wins.</div></div>
<div class="box" style="padding:22px 30px"><div class="bt" style="font-size:33px">Optional, off by default</div><div class="bd" style="font-size:25px;margin-top:8px">No bot? Everything works from in-game and console commands.</div></div>
</div></div>'''
discord=info_card(BRAND,"Discord and Telegram","Approve requests without logging in",disc)

Rl=[("Survives restarts and outages","Requests live in SQLite. If Discord or Telegram is down, notifications wait in an outbox and go out later."),
    ("Vanilla whitelist stays in charge","Gatehouse only adds and removes names on Minecraft's own whitelist. Remove the mod and nothing breaks."),
    ("Spam-proof","Rate limits for new requests, a pending cap, a cooldown after a denial and per-player blocks."),
    ("Private by design","No IP addresses stored. Bot tokens can come from environment variables and are never written back.")]
rb="".join(f'<div class="box"><div class="bt">{a}</div><div class="bd">{b}</div></div>' for a,b in Rl)
rel=info_card(BRAND,"Built for real servers","Reliable, quiet, and safe to leave running",f'<div class="grid" style="grid-template-columns:1fr 1fr;grid-template-rows:1fr 1fr">{rb}</div>')

rows=[("1.21.1","✓","✓","—","1.2.2"),("1.20.1","—","—","✓","1.2.2"),("1.14.4 to 1.21.4","✓","—","—","1.0.2 (older builds)")]
tb="".join(f'<tr><td class="v">{a}</td>'+"".join(f'<td class="{"y" if x=="✓" else "n"}">{x}</td>' for x in (b,c,d))+f'<td class="m">{e}</td></tr>' for a,b,c,d,e in rows)
css=".t{width:100%;border-collapse:collapse;font-family:'Space Grotesk';font-size:44px}.t th{font-size:30px;color:var(--muted);text-align:center;padding:12px;font-weight:500;text-transform:uppercase;letter-spacing:.12em}.t td{text-align:center;padding:22px 12px;border-top:2px solid var(--line)}.t td.v{text-align:left;font-weight:700}.t td.m{font-size:32px;color:var(--muted)}.y{color:#3ccf7a;font-weight:700}.n{color:rgba(255,255,255,.25)}"
ver=info_card(BRAND,"Supported versions","Fabric, Forge and NeoForge",f'<table class="t"><tr><th style="text-align:left">Minecraft</th><th>Fabric</th><th>NeoForge</th><th>Forge</th><th>Gatehouse</th></tr>{tb}</table><div class="bd" style="margin-top:28px">Server-side only. For servers with online-mode=false and white-list=true. Players install nothing.</div>',css)

cards=[
 ('01-title',title()),
 ('02-request',F(C+'gh_reject_new.png',"Players ask just by trying to join","Not whitelisted? Gatehouse files a request and tells the player to try again after approval.")),
 ('03-how',how),
 ('04-queue',F(C+'gh_requests.png',"Every request in one queue","/gatehouse requests lists pending players with their attempt count. Filter by pending, approved, denied or blocked.")),
 ('05-show',F(C+'gh_show.png',"All the details in one line","/gatehouse show <name> gives the request, its status, the offline UUID and how often they tried.")),
 ('06-approve',F(C+'gh_approve.png',"Approve with one command","/gatehouse approve <name> adds them to Minecraft's own whitelist and records who approved it.")),
 ('07-joined',F(R+'gh_joined.png',"They reconnect and play","Alex_Builds was approved and is now in the player list. No client mod, no sign-up page.",focus="center top")),
 ('08-discord',discord),
 ('09-pending',F(C+'gh_reject_pending.png',"No duplicate requests","Trying again does not spam your staff. The player is told the request is still pending.")),
 ('10-denied',F(C+'gh_reject_denied.png',"Denied players wait it out","A denial comes with a cooldown (24 hours by default) before they can ask again.")),
 ('11-blocked',F(C+'gh_reject_blocked.png',"Block troublemakers for good","/gatehouse block stops all future requests from that name until you unblock it.")),
 ('12-history',F(C+'gh_requests_all.png',"Full history, nothing forgotten","/gatehouse requests all shows approved, denied, blocked and pending requests together.")),
 ('13-undo',F(C+'gh_undo.png',"Made a mistake? Undo it","/gatehouse undo reopens a decision and takes the name back off the whitelist.")),
 ('14-reliable',rel),
 ('15-language',F(C+'gh_reject_ro.png',"Speaks your players' language","Every player and staff message is translatable. English and Romanian ship in the jar.")),
 ('16-commands',F(C+'gh_tabcomplete.png',"Everything under /gatehouse","Tab-complete for every action. Separate permission levels for viewing, deciding and managing.")),
 ('17-versions',ver),
]
O2='/tmp/promo/gatehouse/gallery/'
import shutil; shutil.rmtree(O2,ignore_errors=True)
J=[(*c,O2+f'gallery-{k}.png') for k,c in cards]
B2=dict(BRAND,tagline='Whitelist requests that run themselves. Approve in game, on Discord or on Telegram.',chips=['Fabric · Forge · NeoForge','MC 1.20.1 and 1.21.1','Server-side'])
J.append((*header_banner(B2,TOWER),O2+'banner.png'))
render_all(J)
