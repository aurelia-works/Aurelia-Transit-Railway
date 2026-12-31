"""Browser regression for stale Station Studio actions (synthetic HTTP fixtures, not planner validation).

Run with Python and Playwright installed: python tools/studio_race.py fabric/src/main/resources/studio [--ingame].
Set STUDIO_TEST_CHROMIUM to use an installed Chromium; set STUDIO_TEST_OUTPUT for evidence outside the checkout.
"""
import asyncio, json, os, pathlib, sys, urllib.parse
from playwright.async_api import async_playwright
ROOT=pathlib.Path(sys.argv[1])
INGAME="true" if "--ingame" in sys.argv else "false"
OUTPUT=pathlib.Path(os.environ.get("STUDIO_TEST_OUTPUT", "."))
options=dict(looks=[["AUTO","Auto"],["AMSTERDAM","Amsterdam"],["PARIS","Paris"]],layouts=[["AUTO","Auto"],["SIDE","Side"],["ISLAND","Island"]],roofs=[["AUTO","Auto"],["CANOPIES","Canopies"]],sizes=[["AUTO","Auto"],["SMALL","Small"]],tracks=[1,32],length=[16,288,64],classes=[["auto","Auto"],["city","City"],["grand","Grand"]],eras=[["auto","Auto"],["modern","Modern"]],facings=[["auto","Auto"]],maxTyped=1000,maxName=100,maxPlatforms=16,presets=[],blocks=[])
def fixture(title):
 b=dict(mode="through",layout="side",platforms=1,tracks=2,faces=2,length=64,style="plain",building="no building",scale="-",roof="open",footbridge=False,name=title)
 return dict(title=title,text=title,cells=[],models=[],roles=[],faceLabels=[],built=b,requested=dict(mode="through",layout="Auto",tracks=2,length=64,look="Auto",building=False,size="Auto",roof="Auto"),size=dict(width=1,length=64,height=1,blocks=0),ms=1,understood=[],warnings=[],ignored=[],defaulted=[],violations=[],checks=[],buildable=True)
async def main():
 async with async_playwright() as p:
  browser=await p.chromium.launch(executable_path=os.environ.get("STUDIO_TEST_CHROMIUM"),headless=True,args=["--no-sandbox","--disable-webgl"])
  page=await browser.new_page(viewport={"width":1440,"height":900})
  await page.add_init_script("crypto.getRandomValues = values => { values.fill(3); return values; };")
  pending=[]; exports=[]; errors=[]; enabled=[]; calls=[]; sends=[]
  page.on("pageerror",lambda e: errors.append(str(e)))
  async def route(r):
   path=urllib.parse.urlparse(r.request.url).path.strip("/")
   if path=="api/options": return await r.fulfill(json=options)
   if path=="api/plan":
    gate=asyncio.Event(); pending.append(gate); n=len(pending)
    await gate.wait()
    if n==4: return await r.fulfill(status=500,body="Fixture planning failure")
    return await r.fulfill(json=fixture(f"Plan {n}"))
   if path=="api/export":
    gate=asyncio.Event(); exports.append(gate); await gate.wait(); return await r.fulfill(status=500,body="Fixture export failure")
   if path=="api/send":
    gate=asyncio.Event()
    fields=urllib.parse.parse_qs(r.request.post_data or "")
    sends.append((fields["action"][0],gate))
    await gate.wait()
    if len(sends)==2: return await r.abort()
    return await r.fulfill(status=200,body="Fixture action queued")
   if path=="api/stations": return await r.fulfill(json={"stations":[]})
   # Unanswered: the page's heartbeat asks again after a failed plan, which would shift the numbers below.
   if path=="api/version": return await asyncio.Event().wait()
   if path.startswith("api/"): return await r.fulfill(status=404)
   if path in ("","index.html"):
    return await r.fulfill(content_type="text/html",body=(ROOT/"index.html").read_text().replace("{{INGAME}}",INGAME).replace("{{PAGE}}","station"))
   if (ROOT/path).is_file(): return await r.fulfill(path=str(ROOT/path))
   await r.fulfill(status=404)
  await page.route("http://studio.test/**",route)
  await page.goto("http://studio.test/")
  async def count(n):
   for _ in range(100):
    if len(pending)>=n:return
    await asyncio.sleep(.03)
   raise AssertionError((len(pending),errors,await page.locator("#banner").inner_text()))
  async def state(label):
   enabled.append((label,await page.locator("#copyCmd").is_enabled(),await page.locator("#exportBtn").is_enabled(),await page.locator("[data-send=plan]").is_enabled(),await page.locator("[data-send=build]").is_enabled()))
  await count(1); await state("initial pending")
  pending[0].set()
  await page.wait_for_function("document.querySelector('#topStatus').textContent.includes('Plan 1')")
  await state("completed")
  await page.locator("#name").fill("new name"); await state("changed before debounce")
  await count(2); await state("request pending"); await page.screenshot(path=str(OUTPUT/f"studio-pending-{INGAME}.png"))
  await page.locator("#name").fill("later edit")
  pending[1].set()
  await asyncio.sleep(.15); await state("obsolete response before debounce")
  await count(3); pending[2].set()
  await page.wait_for_function("document.querySelector('#topStatus').textContent.includes('Plan 3')")
  await state("newest completed")
  await page.locator("#exportBtn").click()
  for _ in range(100):
   if exports: break
   await asyncio.sleep(.02)
  assert len(exports)==1
  await page.locator("#name").fill("invalid plan"); await count(4); pending[3].set()
  await page.wait_for_function("document.querySelector('#status').textContent.includes('Fixture planning failure')")
  await state("failed plan")
  await page.locator("#name").fill("retry"); await count(5)
  exports[0].set()
  await page.wait_for_function("document.querySelector('#exportNote').textContent.includes('could not write')")
  await state("export completed during pending plan")
  pending[4].set()
  await page.wait_for_function("document.querySelector('#topStatus').textContent.includes('Plan 5')")
  await state("retry completed")
  await page.locator("#exportBtn").click()
  for _ in range(100):
   if len(exports)==2:break
   await asyncio.sleep(.02)
  await page.locator("#name").fill("next plan"); await count(6); pending[5].set()
  await page.wait_for_function("document.querySelector('#topStatus').textContent.includes('Plan 6')")
  await state("new plan completed during export")
  exports[1].set()
  await page.wait_for_function("!document.querySelector('#exportBtn').disabled")
  await state("export completed with current plan")

  if INGAME=="true":
   # A game action is asynchronous. A second click can otherwise queue another
   # undo (of a different build), or a build and a cancel out of order.
   async def sends_count(n):
    for _ in range(100):
     if len(sends)>=n:return
     await asyncio.sleep(.02)
    raise AssertionError((len(sends),errors))
   await page.locator("[data-send=undo]").click()
   await sends_count(1)
   # Native HTMLElement.click() mirrors a user's rapid second click: disabled
   # buttons don't dispatch a click. Do not fake an API-level acknowledgement.
   await page.locator("[data-send=undo]").evaluate("(b) => b.click()")
   await page.locator("[data-send=cancel]").evaluate("(b) => b.click()")
   await asyncio.sleep(.15)
   assert len(sends)==1, [action for action,_ in sends]
   assert await page.locator("[data-send]:disabled").count()==4
   assert await page.locator("#copyCmd").is_enabled()
   await page.locator("#name").fill("edited during send")
   await count(7); pending[6].set()
   await page.wait_for_function("document.querySelector('#topStatus').textContent.includes('Plan 7')")
   # A new preview must not unlock the world actions before the prior send ends.
   assert await page.locator("[data-send]:disabled").count()==4
   assert await page.locator("#copyCmd").is_enabled()
   sends[0][1].set()
   await page.wait_for_function("document.querySelectorAll('[data-send]:disabled').length===0")
   await page.locator("[data-send=build]").click()
   await sends_count(2)
   await page.locator("#name").fill("edited before failed send")
   await count(8)
   sends[1][1].set()  # transport failure still releases the send lock
   await page.wait_for_function("document.querySelector('#sent').textContent.includes('did not answer')")
   assert await page.locator("[data-send=undo]").is_enabled()
   assert await page.locator("[data-send=cancel]").is_enabled()
   assert await page.locator("[data-send=plan]").is_disabled()
   assert await page.locator("[data-send=build]").is_disabled()
   pending[7].set()
   await page.wait_for_function("document.querySelectorAll('[data-send]:disabled').length===0")
   assert [action for action,_ in sends]==["undo","build"]

  print(json.dumps(dict(states=enabled,game_sends=[action for action,_ in sends],errors=errors)))
  await page.screenshot(path=str(OUTPUT/"studio-race.png"))
  await browser.close()
  expected=[(False,False),(True,True),(False,False),(False,False),(False,False),(True,True),(False,False),(False,False),(True,True),(True,False),(True,True)]
  assert [tuple(x[1:3]) for x in enabled]==expected
  assert [tuple(x[3:5]) for x in enabled]==[(a,a) for a,_ in expected], enabled
  assert not errors,errors
asyncio.run(main())
