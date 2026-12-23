import { randomUUID } from 'node:crypto';
import { test, expect, waitUntil } from '@plugwright/runner';
import mysql from 'mysql2/promise';
import { realtyReady, rte, settled } from './support/realty.js';

/*
 * Whether Realty can use the Business plugin's API, although Business enables after it. Needs
 * Treasury and Business:
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=firm-staff -PeconomyDir=<dir>
 */

const RUN = Date.now().toString(36).slice(-5);

async function firmOf(name: string): Promise<{ firmId: number; accountId: number }> {
    const db = await mysql.createConnection(
        { host: '127.0.0.1', port: 3317, user: 'root', password: 'root', database: 'treasury' });
    try {
        let row: any;
        await waitUntil(async () => {
            const [rows] = await db.query<any[]>(
                'SELECT firm_id, default_account_id FROM firm WHERE display_name = ?', [name]);
            row = rows[0];
            return row?.default_account_id != null;
        }, { timeout: 10000, interval: 250, message: `Business never stored the firm ${name}` });
        return { firmId: row.firm_id, accountId: row.default_account_id };
    } finally {
        await db.end();
    }
}

test('Realty reads a firm\'s proprietor and staff from Business', async ({ server, player }) => {
    await realtyReady(server);
    const owner = player.bot.player.uuid;
    const employee = randomUUID();
    const name = `Staff${RUN}`;
    await rte(server, `firm ${owner} ${name}`);
    expect(await settled(server, `firm:${owner}`)).toBe('created');
    const { firmId, accountId } = await firmOf(name);
    await rte(server, `hire ${firmId} ${employee} ${owner}`);
    expect(await settled(server, `hire:${employee}`)).toBe('hired');

    await rte(server, `firmstaff ${accountId}`);
    const read = await settled(server, `firmstaff:${accountId}`);
    console.log(`firmstaff: ${read}`);
    // The map's order is not fixed, so the parts are looked for one by one.
    expect(read).toContain(`Staff[firmId=${firmId}, disbanded=false, proprietor=${owner}, `);
    expect(read).toContain(`${owner}=Proprietor`);
    expect(read).toContain(`${employee}=Employee`);
});

test('an account no firm has is not mistaken for a failure', async ({ server }) => {
    await realtyReady(server);
    await rte(server, 'firmstaff 999999');
    expect(await settled(server, 'firmstaff:999999')).toBe('NoFirm[]');
});
