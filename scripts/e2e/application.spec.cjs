const {test,expect}=require('@playwright/test');
async function login(page,name='coordinateur'){
  await page.goto('/');await page.locator(`[data-id="${name}"]`).click();await page.locator('button[type=submit]').click();await expect(page.locator('.overview-hero')).toBeVisible();
}
async function command(page,action,sectorId,testId){
  return page.evaluate(async payload=>{
    const csrf=await(await fetch('/api/auth/csrf')).json();
    const response=await fetch('/api/commands',{method:'POST',headers:{'Content-Type':'application/json',[csrf.headerName]:csrf.token},body:JSON.stringify({requestId:crypto.randomUUID(),...payload})});
    return {status:response.status,...await response.json()};
  },{action,sectorId,testId});
}
async function state(page){return page.evaluate(async()=>await(await fetch('/api/snapshot')).json());}
test('FR par défaut, thèmes persistants, anglais et arabe RTL, navigation responsive',async({page})=>{
  const errors=[];page.on('pageerror',e=>errors.push(e.message));await login(page);
  await expect.poll(async()=>page.evaluate(async()=>{const d=await(await fetch('/api/diagnostics')).json();return d.rmi&&d.jms&&d.jndi;}),{timeout:15000}).toBe(true);
  await expect(page.locator('html')).toHaveAttribute('lang','fr');await expect(page.locator('html')).toHaveAttribute('data-theme','dark');
  await page.locator('[data-action=theme]').click();await expect(page.locator('html')).toHaveAttribute('data-theme','light');
  await page.reload();await expect(page.locator('html')).toHaveAttribute('data-theme','light');
  for(const [language,direction] of [['en','ltr'],['ar','rtl'],['fr','ltr']]){
    await page.locator('#language').selectOption(language);await expect(page.locator('html')).toHaveAttribute('dir',direction);
  }
  for(const view of ['network','investigations','incidents','activity','technology','guide','overview']){
    await page.locator(`[data-page=${view}]`).first().click();await expect(page.locator('#main h1')).toBeVisible();
  }
  await page.setViewportSize({width:390,height:844});expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBe(true);
  await page.locator('[data-action=menu]').click();await expect(page.locator('.sidebar')).toHaveClass(/mobile-open/);expect(errors).toEqual([]);
});
test('scénario complet, verrouillage, analyse et clôture vérifiée',async({page})=>{
  await login(page);for(const t of (await state(page)).state.investigations.filter(t=>t.status==='ACTIVE'))await command(page,'CANCEL_TEST',null,t.id);
  expect((await command(page,'RESET')).ok).toBe(true);
  await expect.poll(async()=> (await state(page)).state.sectors.every(s=>s.samples.length>=3),{timeout:12000}).toBe(true);
  await page.locator('[data-action=inject]').first().click();await page.locator('#sector-choice').selectOption('B2');await page.locator('[data-action=confirm-command]').click();
  await expect.poll(async()=> (await state(page)).state.incidents.length,{timeout:12000}).toBe(1);
  await page.locator('[data-page=incidents]').first().click();await page.locator('[data-action=start][data-id=B2]').click();await page.locator('[data-action=confirm-command]').click();
  await expect.poll(async()=> (await state(page)).state.investigations.length).toBe(1);
  expect((await command(page,'START_TEST','B1')).code).toBe('SECTOR_LOCKED');
  await page.locator('[data-page=investigations]').first().click();await expect(page.locator('[data-action=finish]')).toBeEnabled({timeout:14000});
  // Le minimum temporel côté UI n'est qu'indicatif ; le serveur vérifie aussi 3 mesures après stabilisation.
  await expect.poll(async()=>{const s=(await state(page)).state;const test=s.investigations[0];return s.sectors.find(s=>s.id==='B2').samples.filter(v=>v.time>test.startedAt+2000).length;},{timeout:8000}).toBeGreaterThanOrEqual(3);
  await page.locator('[data-action=finish]').click();await expect(page.locator('.test-result')).toContainText('Baisse significative');
  expect((await command(page,'REPAIR','B2')).ok).toBe(true);
  await expect.poll(async()=>{const s=(await state(page)).state.sectors.find(s=>s.id==='B2');return s.samples.filter(v=>v.time>s.repairedAt&&v.rate<s.baseline+2).length;},{timeout:12000}).toBeGreaterThanOrEqual(3);
  expect((await command(page,'RESOLVE','B2')).ok).toBe(true);
});
test('un agent ne peut pas injecter une anomalie même via HTTP direct',async({page})=>{
  await login(page,'yassine');await expect(page.locator('[data-action=inject]')).toHaveCount(0);expect((await command(page,'INJECT','A1')).status).toBe(403);
});
