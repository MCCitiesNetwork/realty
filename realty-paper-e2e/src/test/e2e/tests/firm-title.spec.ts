import { randomUUID } from 'node:crypto';
import { test, expect, waitUntil, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import { accountId, firm, firmAccount, firmOf, reply } from './support/economy.js';
import { database, freehold, rte, settled } from './support/realty.js';

/*
 * A firm as a plot's titleholder. Needs Treasury and Business:
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=firm-title -PeconomyDir=<dir>
 *
 * The bots are not operators when they give a plot away, so nothing here passes by the
 * `.others` permission.
 */

const RUN = Date.now().toString(36).slice(-5);

/** A plot whose title the bot holds. The console gives it, so the bot needs no permission for that. */
async function plotOf(server: ServerWrapper, player: PlayerWrapper, id: string, x: number): Promise<void> {
    await freehold(server, id, x, 0, x + 10, 10);
    await server.execute(`realty transfer plr:${player.username} ${id}`);
    await waitUntil(async () => (await people(server, id)).owners === player.bot.player.uuid,
        { timeout: 10000, interval: 250, message: `${id} was never given to ${player.username}` });
}

/** Lets a bot that is not an operator use /realty transfer, on its own plots only. */
async function allowTransfer(server: ServerWrapper, player: PlayerWrapper): Promise<void> {
    await server.execute(`deop ${player.username}`);
    await server.execute(`lp user ${player.username} permission set realty.command.transfer true`);
    await server.execute(`lp user ${player.username} permission set realty.command.transfer.others false`);
}

async function people(server: ServerWrapper, id: string): Promise<{ owners: string; ownerGroups: string }> {
    const found = /^owners=(\S*) ownerGroups=(\S*) /.exec(await rte(server, `people ${id}`));
    if (!found) {
        throw new Error(`rte people ${id} gave no owners`);
    }
    return { owners: found[1], ownerGroups: found[2] };
}

/** The Treasury account that holds the plot's title, or null when no account does. */
async function titleAccount(id: string): Promise<number | null> {
    const db = await database();
    try {
        const [rows] = await db.query<any[]>(`
            SELECT a.accountId
            FROM RealtyRegion r
            JOIN Contract c ON c.realtyRegionId = r.realtyRegionId AND c.contractType = 'freehold'
            JOIN FreeholdContract f ON f.freeholdContractId = c.contractId
            LEFT JOIN AccountParty a ON a.partyId = f.titleHolderPartyId
            WHERE r.worldGuardRegionId = ?`, [id]);
        expect(rows.length).toBe(1);
        return rows[0].accountId;
    } finally {
        await db.end();
    }
}

test('a proprietor gives a plot to their firm, and WorldGuard lists the proprietor as owner', async ({ server, player }) => {
    await player.makeOp();
    const name = `Title${RUN}`, region = `e2eft${RUN}`;
    const account = await firm(player, name);
    await plotOf(server, player, region, 30000);
    await allowTransfer(server, player);

    // LuckPerms applies a permission asynchronously, so the first tries may be refused.
    await waitUntil(async () => (await reply(player, `/realty transfer bus:${name} ${region}`, /./)).includes('transferred'),
        { timeout: 15000, interval: 500, message: `${region} was never transferred to the firm` });

    expect(await titleAccount(region)).toBe(account);
    expect(await people(server, region)).toEqual({ owners: player.bot.player.uuid, ownerGroups: '' });
    await reply(player, `/realty info ${region}`, firmAccount(name));
});

test('a plot cannot be given to a firm the player does not manage', async ({ server, player }) => {
    await player.makeOp();
    const name = `Other${RUN}`, region = `e2efo${RUN}`, stranger = randomUUID();
    await plotOf(server, player, region, 30100);
    await rte(server, `firm ${stranger} ${name}`);
    expect(await settled(server, `firm:${stranger}`)).toBe('created');
    await accountId(firmAccount(name), 'BUSINESS');
    await allowTransfer(server, player);

    await waitUntil(async () => (await reply(player, `/realty transfer bus:${name} ${region}`, /./)).includes('only if you'),
        { timeout: 15000, interval: 500, message: 'the transfer was never refused' });

    expect(await titleAccount(region)).toBe(null);
    expect((await people(server, region)).owners).toBe(player.bot.player.uuid);
});

test('when a firm is disbanded its plots and leases pass to its proprietor', async ({ server, player, createPlayer }) => {
    await player.makeOp();
    const name = `Shut${RUN}`, region = `e2efs${RUN}`, lot = `e2efl${RUN}`, boss = player.bot.player.uuid;
    await firm(player, name);
    const { firmId } = await firmOf(name);
    await freehold(server, region, 30400, 0, 30410, 10);
    await reply(player, `/realty transfer bus:${name} ${region}`, 'transferred');
    await rte(server, `wgregion ${lot} 30420 0 30430 10`);
    await reply(player, `/realty register leasehold 1 1d 3 ${lot} --landlord bus:${name}`, 'registered successfully');

    await rte(server, `disband ${firmId} ${boss}`);
    expect(await settled(server, `disband:${firmId}`)).toBe('disbanded');
    await reply(player, '/realty sync', /Checked \d+ plots/);

    expect(await titleAccount(region)).toBe(null);
    expect(await people(server, region)).toEqual({ owners: boss, ownerGroups: '' });
    await reply(player, `/realty info ${lot}`, player.username);

    // Nothing can be paid to the firm's archived account, so this would fail if it were still landlord.
    const tenant = await createPlayer({ username: `Ten${RUN}` });
    await tenant.makeOp();
    await reply(tenant, `/realty rent ${lot}`, 'now leasing');
});
