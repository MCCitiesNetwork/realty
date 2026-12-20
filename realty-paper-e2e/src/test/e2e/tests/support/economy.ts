import { expect, waitUntil, type PlayerWrapper, type ServerWrapper } from '@plugwright/runner';
import mysql from 'mysql2/promise';
import { rte, settled } from './realty.js';

/**
 * What the specs that need Treasury and Business share: a bot's chat replies, and the firms,
 * government accounts and groups they name. Run such a spec with -PeconomyDir.
 */

/** The bot's chat since it was last cleared, as plain text. */
export function received(player: PlayerWrapper): string[] {
    return player.messageBuffer.slice(0) as string[];
}

/**
 * Has the bot run `command` and waits for a reply matching `expected`. On a timeout, the error
 * lists every reply the bot did get.
 */
export async function reply(player: PlayerWrapper, command: string, expected: string | RegExp, timeout = 10000): Promise<string> {
    player.clearMessages();
    player.chat(command);
    const matches = (line: string) => typeof expected === 'string' ? line.includes(expected) : expected.test(line);
    try {
        await waitUntil(() => received(player).some(matches), { timeout, interval: 100 });
    } catch {
        throw new Error(`${command}: no reply matching ${expected}; got:\n  ${received(player).join('\n  ')}`);
    }
    return received(player).find(matches)!;
}

export async function treasury(): Promise<mysql.Connection> {
    return mysql.createConnection({ host: '127.0.0.1', port: 3317, user: 'root', password: 'root', database: 'treasury' });
}

/** The id of the account of that type and display name, once Treasury has stored it. */
export async function accountId(name: string, type: 'GOVERNMENT' | 'BUSINESS'): Promise<number> {
    const db = await treasury();
    try {
        let id: number | undefined;
        await waitUntil(async () => {
            const [rows] = await db.query<any[]>(
                'SELECT account_id FROM accounts WHERE display_name = ? AND account_type = ?', [name, type]);
            id = rows[0]?.account_id;
            return id !== undefined;
        }, { timeout: 10000, interval: 250, message: `Treasury never stored the ${type} account ${name}` });
        return id!;
    } finally {
        await db.end();
    }
}

/**
 * A government account, made by the bot. Treasury answers this command asynchronously, after RCON
 * has returned, so from the console its reply is lost; and its permission is not given to ops.
 */
export async function government(server: ServerWrapper, player: PlayerWrapper, name: string): Promise<number> {
    await server.execute(`lp user ${player.username} permission set treasury.gov.account.create true`);
    // LuckPerms applies the change asynchronously, so the first tries may be refused.
    await waitUntil(async () => (await reply(player, `/gov account create ${name}`, 'TREASURY')).includes('Created'),
        { timeout: 10000, interval: 500, message: `Treasury never created the government account ${name}` });
    console.log(`/gov account create ${name}: ${received(player).join(' | ')}`);
    return accountId(name, 'GOVERNMENT');
}

/** Makes the bot a member of a government account, from the console, and waits for Treasury to store it. */
export async function member(server: ServerWrapper, player: PlayerWrapper, account: string): Promise<void> {
    await server.execute(`gov account member add ${account} ${player.username}`);
    const db = await treasury();
    try {
        await waitUntil(async () => {
            const [rows] = await db.query<any[]>(
                `SELECT 1 FROM account_access m JOIN accounts a ON a.account_id = m.account_id
                 WHERE a.display_name = ? AND m.subject_uuid_bin = UNHEX(REPLACE(?, '-', ''))
                   AND m.level = 'MEMBER' AND m.removed_at IS NULL`,
                [account, player.bot.player.uuid]);
            return rows.length > 0;
        }, { timeout: 10000, interval: 250, message: `Treasury never made the bot a member of ${account}` });
    } finally {
        await db.end();
    }
}

/**
 * The Treasury account Business opens for a firm. Business names it after the firm, not as the
 * firm; Realty shows an account by this name.
 */
export function firmAccount(firmName: string): string {
    return `${firmName} Corporate Account`;
}

/** A firm owned by the bot, made with Business's own command. */
export async function firm(player: PlayerWrapper, name: string): Promise<number> {
    await reply(player, `/firm create ${name}`, /created|incorrect|error|invalid/i);
    console.log(`/firm create ${name}: ${received(player).join(' | ')}`);
    return accountId(firmAccount(name), 'BUSINESS');
}

/**
 * A firm whose name has a space, made through Business's API by the companion: `/firm create`
 * takes one word.
 */
export async function spacedFirm(server: ServerWrapper, player: PlayerWrapper, name: string): Promise<number> {
    const owner = player.bot.player.uuid;
    await rte(server, `firm ${owner} ${name}`);
    expect(await settled(server, `firm:${owner}`)).toBe('created');
    return accountId(firmAccount(name), 'BUSINESS');
}

/** A permission group, made through LuckPerms. */
export async function group(server: ServerWrapper, name: string): Promise<void> {
    console.log(`lp creategroup ${name}: ${(await server.execute(`lp creategroup ${name}`)).trim()}`);
}

/** The ids of a firm and of its first account, once Business has stored them. */
export async function firmOf(name: string): Promise<{ firmId: number; accountId: number }> {
    const db = await treasury();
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
