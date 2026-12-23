import { test, expect, waitUntil, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import { accountId, firm, firmAccount, reply, treasury } from './support/economy.js';
import { database, freehold } from './support/realty.js';

/*
 * Buying, bidding and offering as a firm, with --as. Needs Treasury and Business:
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=buy-as -PeconomyDir=<dir>
 *
 * Realty ends auctions and late payments once a minute, so the last test takes up to three. Give the
 * runner that long with TEST_TIMEOUT=240000 in the environment; its own limit is 30 seconds a test.
 *
 * The companion's plots cost 1000 and nobody holds them.
 */

const RUN = Date.now().toString(36).slice(-5);

interface Posting {
    txn: number;
    amount: number;
    initiator: string;
}

/** What Treasury's ledger holds for an account, oldest first. */
async function postings(account: number): Promise<Posting[]> {
    const db = await treasury();
    try {
        const [rows] = await db.query<any[]>(`
            SELECT p.txn_id, p.amount, LOWER(HEX(t.initiator_uuid_bin)) AS initiator
            FROM ledger_postings p
            JOIN ledger_txns t ON t.txn_id = p.txn_id
            WHERE p.account_id = ?
            ORDER BY p.posting_id`, [account]);
        return rows.map(row => ({ txn: row.txn_id, amount: Number(row.amount), initiator: row.initiator }));
    } finally {
        await db.end();
    }
}

function uuidOf(player: PlayerWrapper): string {
    return player.bot.player.uuid.replaceAll('-', '');
}

/** A firm of the bot's with `amount` in its account. */
async function fundedFirm(player: PlayerWrapper, name: string, amount: number): Promise<number> {
    const account = await firm(player, name);
    player.chat(`/firm deposit ${name} ${amount}`);
    await waitUntil(async () => (await postings(account)).reduce((sum, p) => sum + p.amount, 0) === amount,
        { timeout: 10000, interval: 250, message: `${name} never had ${amount}` });
    return account;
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
        return rows[0].accountId;
    } finally {
        await db.end();
    }
}

async function soldBy(server: ServerWrapper, seller: PlayerWrapper, region: string, x: number): Promise<void> {
    await freehold(server, region, x, 0, x + 10, 10);
    await reply(seller, `/realty transfer plr:${seller.username} ${region}`, 'transferred');
}

test('a firm buys a plot: its account pays, and the ledger names the player', async ({ server, player }) => {
    await player.makeOp();
    const name = `Buys${RUN}`, region = `e2eba${RUN}`;
    const account = await fundedFirm(player, name, 3000);
    const own = (await postings(await personal(player))).length;
    await freehold(server, region, 31000, 0, 31010, 10);

    await reply(player, `/realty buy ${region} --as bus:${name}`, `You bought region ${region}`);

    expect(await titleAccount(region)).toBe(account);
    const paid = (await postings(account)).at(-1)!;
    expect(paid.amount).toBe(-1000);
    expect(paid.initiator).toBe(uuidOf(player));
    expect((await postings(await personal(player))).length).toBe(own);

    const shown = `${firmAccount(name)} (business)`;
    await reply(player, `/realty info ${region}`, shown);
    await reply(player, `/realty history ${region}`, shown);
    await reply(player, `/realty list bus:${name}`, region);
});

/** The bot's own Treasury account. */
async function personal(player: PlayerWrapper): Promise<number> {
    const db = await treasury();
    try {
        const [rows] = await db.query<any[]>(`
            SELECT account_id FROM accounts
            WHERE account_type = 'PERSONAL' AND owner_uuid_bin = UNHEX(?)`, [uuidOf(player)]);
        return rows[0].account_id;
    } finally {
        await db.end();
    }
}

test('a firm\'s offer is accepted by the firm\'s name and paid by the firm', async ({ server, player, createPlayer }) => {
    await player.makeOp();
    const name = `Offr${RUN}`, region = `e2ebo${RUN}`;
    const account = await fundedFirm(player, name, 3000);
    const seller = await createPlayer({ username: `Sell${RUN}` });
    await seller.makeOp();
    await soldBy(server, seller, region, 31100);
    await reply(seller, `/realty offer toggle true ${region}`, region);

    await reply(player, `/realty offer send 500 ${region} --as bus:${name}`, 'placed an offer');
    await reply(player, '/realty offer outbox', `${firmAccount(name)} (business) has offered`);
    await reply(seller, `/realty offer accept bus:${name} ${region}`, 'accepted');

    // The player has no offer of their own, so nothing is paid until they name the firm.
    const example = /add (--as \S+)\.$/.exec(await reply(player, `/realty offer pay 500 ${region}`, 'To act for it, add'));
    expect(example).not.toBe(null);
    expect((await postings(account)).length).toBe(1);

    await reply(player, `/realty offer pay 500 ${region} ${example![1]}`, 'successfully transferred');
    expect(await titleAccount(region)).toBe(account);
    expect((await postings(account)).at(-1)!.amount).toBe(-500);
});

test('a firm\'s part-paid bid expires and goes back to the firm', async ({ server, player, createPlayer }) => {
    if (Number(process.env.TEST_TIMEOUT ?? 0) < 240000) {
        throw new Error('run this spec with TEST_TIMEOUT=240000; see the top of the file');
    }
    await player.makeOp();
    const name = `Bids${RUN}`, region = `e2ebb${RUN}`;
    const account = await fundedFirm(player, name, 3000);
    const seller = await createPlayer({ username: `Auct${RUN}` });
    await seller.makeOp();
    await soldBy(server, seller, region, 31200);
    await reply(seller, `/realty auction 5s 30s 100 10 ${region}`, 'started an auction');

    await reply(player, `/realty auction bid 400 ${region} --as bus:${name}`, 'successfully placed a bid');
    await waitUntil(async () => /Paid/.test(await reply(player, `/realty auction paybid 150 ${region} --as bus:${name}`, /./)),
        { timeout: 75000, interval: 1000, message: 'the firm never won the auction' });
    expect((await postings(account)).at(-1)!.amount).toBe(-150);

    await waitUntil(async () => (await postings(account)).at(-1)!.amount === 150,
        { timeout: 100000, interval: 2000, message: 'the 150 was never refunded to the firm' });
    expect(await titleAccount(region)).toBe(null);
    expect((await postings(account)).reduce((sum, p) => sum + p.amount, 0)).toBe(3000);
});
