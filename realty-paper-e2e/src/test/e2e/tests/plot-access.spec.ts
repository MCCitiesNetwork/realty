import { test, expect, waitUntil, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import { firm, firmOf, received, reply } from './support/economy.js';
import { floor, freehold, rte, settled } from './support/realty.js';

/*
 * Who may build on a firm's plot. Needs Treasury and Business:
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=plot-access -PeconomyDir=<dir>
 */

const RUN = Date.now().toString(36).slice(-5);
const Y = 150;

/** Puts the bot, in creative so that one hit breaks a block, on a stone floor in the plot. */
async function standOn(server: ServerWrapper, player: PlayerWrapper, x: number, z: number): Promise<void> {
    await server.execute(`deop ${player.username}`);
    await server.execute(`gamemode creative ${player.username}`);
    await player.teleport(x + 0.5, Y, z + 0.5);
    await floor(server, x, Y, z);
}

/** The block as the bot sees it. */
function seen(player: PlayerWrapper, x: number, y: number, z: number) {
    return player.bot.blockAt(player.bot.entity.position.clone().set(x, y, z));
}

/** Has the bot hit the block until it breaks or WorldGuard refuses. Says whether it broke. */
async function breaks(server: ServerWrapper, player: PlayerWrapper, x: number, y: number, z: number): Promise<boolean> {
    expect(await rte(server, `block ${x} ${y} ${z}`)).toBe('block=STONE');
    await waitUntil(() => seen(player, x, y, z)?.name === 'stone',
        { timeout: 10000, interval: 100, message: `the bot never saw the stone at ${x} ${y} ${z}` });
    // WorldGuard refuses aloud at most twice a second. A hit refused in silence leaves the bot seeing
    // air where the server kept the stone, so it would never hit again.
    await new Promise(resolve => setTimeout(resolve, 1000));
    player.clearMessages();
    let broke = false;
    await waitUntil(async () => {
        const block = seen(player, x, y, z);
        if (block?.name === 'stone') {
            await player.bot.dig(block, true).catch(() => { /* refused: the server puts the block back */ });
        }
        broke = (await rte(server, `block ${x} ${y} ${z}`)) === 'block=AIR';
        return broke || received(player).some(line => /can't break/i.test(line));
    }, { timeout: 10000, interval: 600, message: 'the block neither broke nor was refused' });
    return broke;
}

test('a firm\'s staff build on its plot only while the firm is added and employs them', async ({ server, player, createPlayer }) => {
    await player.makeOp();
    const name = `Build${RUN}`, region = `e2epa${RUN}`, x = 30205, z = 5;
    await firm(player, name);
    const { firmId } = await firmOf(name);
    await freehold(server, region, 30200, 0, 30210, 10);
    await reply(player, `/realty transfer bus:${name} ${region}`, 'transferred');

    const employee = await createPlayer({ username: `Emp${RUN}` });
    const worker = employee.bot.player.uuid, boss = player.bot.player.uuid;
    await rte(server, `hire ${firmId} ${worker} ${boss}`);
    expect(await settled(server, `hire:${worker}`)).toBe('hired');
    await standOn(server, employee, x, z);

    expect(await breaks(server, employee, x + 1, Y - 1, z)).toBe(false);

    await reply(player, `/realty add bus:${name} ${region}`, `Added all staff of ${name} to ${region}`);
    expect(await breaks(server, employee, x + 1, Y - 1, z)).toBe(true);
    await reply(player, `/realty info ${region}`, `bus:${name}`);
    await reply(player, `/realty remove ${employee.username} ${region}`, `has access through bus:${name}`);

    await rte(server, `fire ${firmId} ${worker} ${boss}`);
    expect(await settled(server, `fire:${worker}`)).toBe('fired');
    await reply(player, '/realty sync', /Checked \d+ plots/);
    expect(await breaks(server, employee, x - 1, Y - 1, z)).toBe(false);
});

test('a role lets in only the staff who hold it, and is removed by the same name', async ({ server, player, createPlayer }) => {
    await player.makeOp();
    const name = `Role${RUN}`, region = `e2epr${RUN}`, x = 30305, z = 5;
    await firm(player, name);
    const { firmId } = await firmOf(name);
    await freehold(server, region, 30300, 0, 30310, 10);

    const employee = await createPlayer({ username: `Rol${RUN}` });
    const worker = employee.bot.player.uuid;
    await rte(server, `hire ${firmId} ${worker} ${player.bot.player.uuid}`);
    expect(await settled(server, `hire:${worker}`)).toBe('hired');
    await standOn(server, employee, x, z);

    await reply(player, `/realty add bus:${name}/Proprietor ${region}`, `Added ${name}'s Proprietor role to ${region}`);
    expect(await breaks(server, employee, x + 1, Y - 1, z)).toBe(false);
    await reply(player, `/realty add bus:${name}/Employee ${region}`, `Added ${name}'s Employee role to ${region}`);
    expect(await breaks(server, employee, x + 1, Y - 1, z)).toBe(true);
    await reply(player, `/realty remove bus:${name}/employee ${region}`, `Removed ${name}'s`);
    expect(await breaks(server, employee, x - 1, Y - 1, z)).toBe(false);
    await reply(player, `/realty add bus:${name}/Wizard ${region}`, `${name} has no role Wizard`);
});
