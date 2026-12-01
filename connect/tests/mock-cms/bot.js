// A player for the mock-site test: joins an offline-mode server with mineflayer, waits until the plugin
// reports it in sync.players, queues commands for its own identity, and checks what reached the game.
// usage: node bot.js <mc-host> <mc-port> <mock-url> <mc-version>
const mineflayer = require('mineflayer');

const [host, port, mock, version] = process.argv.slice(2);
const NAME = 'FluteBot';
const sleep = ms => new Promise(r => setTimeout(r, ms));
const state = async () => (await fetch(mock + '/test/state')).json();
const fail = msg => { console.log('FAIL: ' + msg); process.exit(1); };

function command(id, action, args, extra = {}) {
  return { id, claim_token: 'p' + id, kind: action === 'raw' ? 'raw' : 'action',
    command: action === 'raw' ? args : null, action: action === 'raw' ? null : action,
    args: action === 'raw' ? {} : args, player: null, require_online: true, delay: 0, expires_at: null,
    attempt: 1, ...extra };
}

(async () => {
  const bot = mineflayer.createBot({ host, port: Number(port), username: NAME, version, auth: 'offline' });
  const chat = [];
  bot.on('messagestr', m => chat.push(m));
  bot.on('kicked', r => console.log('kicked: ' + JSON.stringify(r)));
  bot.on('error', e => fail('bot error ' + e.message));
  await new Promise(r => bot.once('spawn', r));
  console.log('spawned');

  let identity = null;
  for (let i = 0; i < 40 && !identity; i++) {
    await sleep(1000);
    const players = ((await state()).last_sync_body || {}).players || [];
    identity = (players.find(p => p.name === NAME) || {}).identity || null;
  }
  if (!identity) fail('the plugin never reported the bot in sync.players');
  console.log('reported as ' + JSON.stringify(identity));

  const player = { identity, name: NAME };
  const cmds = [
    command(101, 'minecraft.item.give', { item: 'minecraft:diamond', amount: 5 }),
    command(102, 'minecraft.item.give', { item: 'minecraft:not_a_real_item' }),
    command(103, 'message.player', { text: 'hello from the mock site' }),
    command(104, 'minecraft.item.give', { item: 'minecraft:stone', amount: 6400, on_full: 'defer' }),
    command(105, 'minecraft.item.give', { item: 'minecraft:oak_log', amount: 20, components: '[max_stack_size=16]' }),
    command(106, 'minecraft.item.give', { item: 'minecraft:diamond', amount: 101, components: '[max_stack_size=1]' }),
  ].map(c => ({ ...c, player }));
  await fetch(mock + '/test/enqueue', { method: 'POST', body: JSON.stringify(cmds) });
  await sleep(15000);

  const count = name => bot.inventory.items().filter(i => i.name === name).reduce((n, i) => n + i.count, 0);
  const result = { diamond: count('diamond'), oak_log: count('oak_log'), stone: count('stone'),
    oakStacks: bot.inventory.items().filter(i => i.name === 'oak_log').map(i => i.count).sort() };
  console.log('inventory ' + JSON.stringify(result));
  console.log('chat ' + JSON.stringify(chat.slice(-10)));
  if (result.diamond !== 5) fail('expected 5 diamonds');
  if (result.oak_log !== 20 || JSON.stringify(result.oakStacks) !== '[16,4]') fail('expected oak logs as 16 + 4');
  if (result.stone !== 0) fail('a give that does not fit must give nothing');
  if (!chat.some(m => m.includes('hello from the mock site'))) fail('message.player did not arrive');
  if (!chat.some(m => /inventory|инвентарь|інвентар/i.test(m))) fail('no "inventory full" notice');

  // player commands: the site call runs off-thread, the reply comes back in the player's region
  const said = async (cmd, re) => {
    const from = chat.length;
    bot.chat(cmd);
    for (let i = 0; i < 20; i++) {
      await sleep(500);
      if (chat.slice(from).some(m => re.test(m))) return;
    }
    fail(cmd + ' got no reply matching ' + re + ': ' + JSON.stringify(chat.slice(from)));
  };
  await said('/link VALID123', /testplayer42/);
  await said('/balance', /12\.5/);

  const opened = () => new Promise((r, j) => { bot.once('windowOpen', r); setTimeout(() => j(new Error('no menu window')), 10000); });
  let win = opened();
  bot.chat('/menu');
  let w = await win.catch(e => fail(e.message));
  if (!w.slots[10] || w.slots[10].name !== 'player_head') fail('menu slot 10 is not the profile page: ' + JSON.stringify(w.slots[10]));
  win = opened();
  await bot.clickWindow(10, 0, 0);
  w = await win.catch(e => fail('page click: ' + e.message));
  const from = chat.length;
  await bot.clickWindow(10, 0, 0);
  for (let i = 0; i < 20 && !chat.slice(from).some(m => m.includes('mock/link/login')); i++) await sleep(500);
  if (!chat.slice(from).some(m => m.includes('mock/link/login'))) fail('menu action answer did not reach chat: ' + JSON.stringify(chat.slice(from)));
  console.log('player commands and menu ok');

  // a death with the bot as the victim, then a kick through the player's region
  await fetch(mock + '/test/enqueue', { method: 'POST', body: JSON.stringify([
    { ...command(107, 'raw', 'kill ' + NAME), player },
    { ...command(108, 'player.kick', { reason: 'bye from the mock site' }), player, delay: 3 },
  ]) });
  const kicked = await new Promise(r => { bot.once('end', () => r(true)); setTimeout(() => r(false), 30000); });
  if (!kicked) fail('player.kick did not disconnect the bot');
  console.log('PASS: bot checks');
  process.exit(0);
})().catch(e => fail(e.stack));
