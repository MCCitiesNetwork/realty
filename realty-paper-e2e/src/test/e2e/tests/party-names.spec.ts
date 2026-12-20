import { test, expect, sleep, waitUntil, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { received, reply, government, member, firmAccount, firm, spacedFirm, group } from './support/economy.js';
import { realtyReady, rte } from './support/realty.js';

/*
 * The live checks of the party-name prefixes (docs/superpowers/plans/2026-11-21-party-name-prefixes.md,
 * task 6, and the spec's live-check list). They need Treasury and Business, so run them with
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=party-names -PeconomyDir=<dir>
 *
 * where <dir> holds the four jars of a hibernia-economy release.
 *
 * The database outlives a run, so every name made here carries a suffix of its own run. Each test
 * gets a fresh bot, so each makes the firms it needs: only a firm's owner may give it a role.
 */

const RUN = Date.now().toString(36).slice(-5);

/** The server's run directory, found from the working directory up. */
function runDir(): string {
    for (let dir = process.cwd(); ; dir = dirname(dir)) {
        const run = join(dir, 'generated', 'local', 'run');
        if (existsSync(join(run, 'logs', 'latest.log'))) {
            return run;
        }
        if (dirname(dir) === dir) {
            throw new Error(`no server run directory above ${process.cwd()}`);
        }
    }
}

function serverLog(): string {
    return readFileSync(join(runDir(), 'logs', 'latest.log'), 'utf8');
}

/** A leasehold over a fresh WorldGuard region far from the others, held by the bot as landlord. */
async function leasehold(server: ServerWrapper, player: PlayerWrapper, id: string, x: number): Promise<void> {
    await realtyReady(server);
    await rte(server, `wgregion ${id} ${x} 0 ${x + 10} 10`);
    await reply(player, `/realty register leasehold 10 1d 1 ${id} --landlord plr:${player.username}`,
        'Rental region registered successfully');
}

/** A WorldEdit selection for /realty create, far from the others. */
async function select(player: PlayerWrapper, x: number): Promise<void> {
    await reply(player, `//pos1 ${x},60,0`, /position/i);
    await reply(player, `//pos2 ${x + 10},80,10`, /position/i);
}

async function landlordShown(player: PlayerWrapper, region: string, shown: string): Promise<void> {
    await reply(player, `/realty info ${region}`, `Landlord: ${shown}`);
}

interface Offered {
    text: string;
    /** The tooltip as the client received it, flattened to text; empty when there is none. */
    tooltip: string;
}

/** What the server suggests for `text`, as the bot's client asks for it. */
async function offeredFor(player: PlayerWrapper, text: string): Promise<Offered[]> {
    const matches: any[] = await (player.bot as any).tabComplete(text, true, false, 5000);
    return matches.map(m => typeof m === 'string'
        ? { text: m, tooltip: '' }
        : { text: m.match, tooltip: m.tooltip === undefined ? '' : JSON.stringify(m.tooltip) });
}

test('Realty runs on Treasury, with Business\'s firm lookup', async ({ server }) => {
    const plugins = await server.execute('plugins');
    for (const plugin of ['Realty', 'Treasury', 'Business', 'ChestShop', 'TreasuryAPI', 'LuckPerms']) {
        expect(plugins).toContain(plugin);
    }
    await realtyReady(server);
    const log = serverLog();
    expect(log).not.toContain('Error occurred while enabling');
    expect(log).not.toMatch(/java\.lang\.(NoClassDefFoundError|LinkageError)/);
    expect(log).toContain('Detected Treasury, using Treasury as the economy provider');
    // The shipped settings.yml names parties this fresh server does not have; shown, not failed.
    for (const line of log.split('\n').filter(line => /ERROR\]: \[Realty\]/.test(line))) {
        console.log(`Realty logged: ${line}`);
    }
});

test('1: set landlord takes bus:, gov:, #<id> and grp:, and each bare name', async ({ server, player }) => {
    await player.makeOp();
    const firmName = `Firm1${RUN}`, govName = `Gov1${RUN}`, groupName = `grp1${RUN}`, region = `e2ell${RUN}`;
    const firmId = await firm(player, firmName);
    await government(server, player, govName);
    await group(server, groupName);
    await reply(player, `/realty group map ${groupName} bus:${firmName}`, `Group ${groupName} now uses the account`);
    await leasehold(server, player, region, 20000);

    const cases: [string, string][] = [
        [`bus:${firmName}`, `${firmAccount(firmName)} (business)`],
        [`gov:${govName}`, `${govName} (government)`],
        [`grp:${groupName}`, `${groupName} (group)`],
        [`#${firmId}`, `${firmAccount(firmName)} (business)`],
        [govName, `${govName} (government)`],
        [groupName, `${groupName} (group)`],
        [firmName, `${firmAccount(firmName)} (business)`],
    ];
    for (const [name, shown] of cases) {
        await reply(player, `/realty set landlord ${name} ${region}`, `set the landlord for ${region} to ${shown}`);
        await landlordShown(player, region, shown);
    }
});

test('2: tab completion offers players bare, and accounts and groups bare and prefixed, each resolving', async ({ server, player }) => {
    await player.makeOp();
    const firmName = `Firm2${RUN}`, govName = `Gov2${RUN}`, groupName = `grp2${RUN}`, region = `e2etab${RUN}`;
    const firmId = await firm(player, firmName);
    // Only the sender's own accounts are offered: a member's.
    await government(server, player, govName);
    await member(server, player, govName);
    await group(server, groupName);
    await reply(player, `/realty group map ${groupName} bus:${firmName}`, `Group ${groupName} now uses the account`);
    await leasehold(server, player, region, 20050);
    // Suggestions are cached for 5 seconds.
    await sleep(6000);

    const withTooltips = await offeredFor(player, '/realty set landlord ');
    console.log(`offered: ${withTooltips.map(o => o.tooltip ? `${o.text} [${o.tooltip}]` : o.text).join(', ')}`);
    const offered = withTooltips.map(o => o.text);
    expect(offered).toContain(player.username);
    expect(offered).not.toContain(`plr:${player.username}`);
    for (const name of [govName, `gov:${govName}`, groupName, `grp:${groupName}`]) {
        expect(offered).toContain(name);
    }
    // Under Business, the firm's account is offered by its id only, named in the tooltip.
    expect(offered.filter(name => name.includes(firmName))).toEqual([]);
    const byId = withTooltips.find(o => o.text === `bus:#${firmId}`);
    expect(byId).toBeDefined();
    expect(byId!.tooltip).toContain(firmAccount(firmName));
    // Every form of an account or group offered names it.
    const forParties = offered.filter(name => name === `bus:#${firmId}`
        || [govName, groupName].some(party => name.includes(party)));
    const replies: string[] = [];
    for (const name of forParties) {
        player.clearMessages();
        player.chat(`/realty set landlord ${name} ${region}`);
        await waitUntil(() => received(player).some(line => line.includes('Realty')), { timeout: 10000 });
        replies.push(`${name} -> ${received(player).join(' ').trim()}`);
        // Back to the bot, so that the next name is a change; already so when the name was refused.
        await reply(player, `/realty set landlord plr:${player.username} ${region}`, 'landlord');
    }
    console.log(`set landlord with each offered name:\n  ${replies.join('\n  ')}`);
    for (const line of replies) {
        expect(line).toContain('set the landlord');
    }
});

test('3: a name that is both a player and a government account needs its prefix', async ({ server, player, createPlayer }) => {
    await player.makeOp();
    const region = `e2eclash${RUN}`, name = `Clash${RUN}`;
    // Treasury refuses a government account named as a player who has joined, so the account comes
    // first and the player joins after it.
    await government(server, player, name);
    const twin = await createPlayer({ username: name });
    expect(twin.username).toBe(name);
    await leasehold(server, player, region, 20100);

    const refusal = await reply(player, `/realty set landlord ${name} ${region}`, 'could mean more than one party');
    console.log(`refusal: ${refusal}`);
    expect(refusal).toContain(`plr:${name}`);
    expect(refusal).toContain(`gov:${name}`);
    await reply(player, `/realty set landlord gov:${name} ${region}`, `set the landlord for ${region} to ${name} (government)`);
    await landlordShown(player, region, `${name} (government)`);
    await reply(player, `/realty set landlord plr:${name} ${region}`, `set the landlord for ${region} to ${name}`);
    await landlordShown(player, region, name);
});

test('4: create freehold takes --authority gov:<name>', async ({ server, player }) => {
    await player.makeOp();
    const govName = `Gov4${RUN}`, region = `e2efh${RUN}`;
    await government(server, player, govName);
    await select(player, 20200);
    await reply(player, `/realty create freehold ${region} --authority gov:${govName}`, `Created region ${region}`);
    await reply(player, `/realty info ${region}`, `Authority: ${govName} (government)`);
});

test('5: group map takes bus:<firm> and refuses a player', async ({ server, player }) => {
    await player.makeOp();
    const firmName = `Firm5${RUN}`, groupName = `grp5${RUN}`;
    await firm(player, firmName);
    await group(server, groupName);
    await reply(player, `/realty group map ${groupName} bus:${firmName}`,
        `Group ${groupName} now uses the account ${firmAccount(firmName)}`);
    // A bare name under group map is looked up among accounts only, so the player is no match.
    await reply(player, `/realty group map ${groupName} ${player.username}`,
        `No player, account or group named ${player.username} was found`);
    await reply(player, `/realty group map ${groupName} plr:${player.username}`, 'cannot be used here');
});

test('6: a firm whose name has a space is named in quotes', async ({ server, player }) => {
    await player.makeOp();
    const firmName = `Firm 6${RUN}`, region = `e2esp${RUN}`, created = `e2espc${RUN}`;
    const firmId = await spacedFirm(server, player, firmName);
    await leasehold(server, player, region, 20300);

    await reply(player, `/realty set landlord "${firmName}" ${region}`, `set the landlord for ${region} to ${firmAccount(firmName)} (business)`);
    await landlordShown(player, region, `${firmAccount(firmName)} (business)`);

    await select(player, 20400);
    await reply(player, `/realty create leasehold ${created} 10 1d 1 --landlord bus:"${firmName}"`, `Created region ${created}`);
    await landlordShown(player, created, `${firmAccount(firmName)} (business)`);

    // The unclosed quote takes the rest of the line, region included, so the region is the one the
    // sender stands in. Outside any region, which is refused first:
    player.clearMessages();
    player.chat(`/realty set landlord "${firmName} ${region}`);
    await sleep(1500);
    console.log(`unclosed quote, outside a region: ${received(player).join(' ').trim()}`);
    // Inside the region:
    await player.teleport(20305, 100, 5);
    await reply(player, `/realty set landlord "${firmName}`, 'A quoted name must end with its closing quote');

    await sleep(6000);
    const offered = await offeredFor(player, '/realty set landlord ');
    const byId = offered.find(o => o.text === `bus:#${firmId}`);
    console.log(`offered for the firm: ${JSON.stringify(byId)}`);
    expect(byId?.tooltip).toContain(firmAccount(firmName));
});

/**
 * Rewrites settings.yml and fees.yml with the given landlord and levy recipient, reloads, and returns
 * what the server logged meanwhile. Put the files back with the returned function.
 */
async function reloadWith(player: PlayerWrapper, authority: string, landlord: string, recipient: string): Promise<string> {
    const settingsFile = join(runDir(), 'plugins', 'Realty', 'settings.yml');
    const feesFile = join(runDir(), 'plugins', 'Realty', 'fees.yml');
    writeFileSync(settingsFile, readFileSync(settingsFile, 'utf8')
        .replace(/^default-freehold-authority:.*(\n[ \t]+.*)*$/m, `default-freehold-authority: ${authority}`)
        .replace(/^default-leasehold-landlord:.*(\n[ \t]+.*)*$/m, `default-leasehold-landlord: ${landlord}`));
    writeFileSync(feesFile, readFileSync(feesFile, 'utf8')
        // Realty writes a levy back with its recipient as a block, so the nested lines go too.
        .replace(/^([ \t]+)recipient:.*(\n\1[ \t]+.*)*$/m, `$1recipient: ${recipient}`));
    const before = serverLog().length;
    expect(await reply(player, '/realty reload', /reload/i, 15000)).toContain('reloaded successfully');
    // The levies compile in the background.
    await sleep(3000);
    const logged = serverLog().slice(before);
    console.log(`logged on reload with landlord ${landlord}, recipient ${recipient}:\n${logged}`);
    return logged;
}

/** Runs `body`, then puts settings.yml and fees.yml back as they were and reloads. */
async function withConfigRestored(server: ServerWrapper, body: () => Promise<void>): Promise<void> {
    const files = ['settings.yml', 'fees.yml'].map(name => join(runDir(), 'plugins', 'Realty', name));
    const saved = files.map(file => readFileSync(file, 'utf8'));
    try {
        await body();
    } finally {
        files.forEach((file, i) => writeFileSync(file, saved[i]));
        await server.execute('realty reload');
    }
}

test('7: a business party given with its type in settings.yml and fees.yml resolves on reload', async ({ server, player }) => {
    await player.makeOp();
    const firmName = `Firm7${RUN}`, govName = `Gov7${RUN}`, missing = `NoFirm${RUN}`, created = `e2ecfg${RUN}`;
    await firm(player, firmName);
    await government(server, player, govName);
    const authority = `{ name: ${govName}, type: government }`;
    await withConfigRestored(server, async () => {
        // The control: a firm that does not exist is reported, for the landlord and for the recipient.
        const control = await reloadWith(player, authority, `{ name: ${missing}, type: business }`,
            `{ name: ${missing}, type: business }`);
        expect(control).toMatch(/default-leasehold-landlord could not be resolved/);
        expect(control).toMatch(/recipient could not be resolved/);

        const logged = await reloadWith(player, authority, `{ name: ${firmName}, type: business }`,
            `{ name: ${firmName}, type: business }`);
        expect(logged).not.toMatch(/could not be resolved|dropped/);

        await select(player, 20500);
        await reply(player, `/realty create leasehold ${created} 10 1d 1`, `Created region ${created}`);
        await landlordShown(player, created, `${firmAccount(firmName)} (business)`);
    });
});

test('7b: a business party given as bus:<firm>, with no type, in settings.yml and fees.yml resolves on reload', async ({ server, player }) => {
    await player.makeOp();
    const firmName = `Firm7b${RUN}`, govName = `Gov7b${RUN}`;
    await firm(player, firmName);
    await government(server, player, govName);
    await withConfigRestored(server, async () => {
        const logged = await reloadWith(player, `{ name: ${govName}, type: government }`,
            `{ name: "bus:${firmName}" }`, `{ name: "bus:${firmName}" }`);
        const written = readFileSync(join(runDir(), 'plugins', 'Realty', 'settings.yml'), 'utf8');
        console.log(`settings.yml after the reload:\n${written.split('\n').slice(0, 12).join('\n')}`);
        expect(logged).not.toMatch(/could not be resolved|dropped/);
    });
});

test('7 (plan): --government is not a flag of set landlord', async ({ server, player }) => {
    await player.makeOp();
    const region = `e2egov${RUN}`;
    await leasehold(server, player, region, 20600);
    const answer = await reply(player, `/realty set landlord ${player.username} ${region} --government`, /flag|government/i);
    console.log(`--government: ${answer}`);
    expect(answer).not.toContain('set the landlord');
});
