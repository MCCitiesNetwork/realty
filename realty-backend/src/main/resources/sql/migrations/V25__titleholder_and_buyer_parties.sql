-- Titleholders and buyers become parties, so that an account or a group can hold a title and buy.
-- The player who typed the command is kept beside the buying party, as placedBy.
--
-- MariaDB commits each ALTER as it runs, so a failure part-way is recovered from a backup. Party
-- rows are created first, each new column is filled before the old one is dropped, and each new
-- unique key is made before its old one goes: the old key is what supports the foreign key on its
-- first column, and InnoDB refuses to drop the last index that does.

CREATE TEMPORARY TABLE NewPlayer (playerUuid UUID PRIMARY KEY);
INSERT INTO NewPlayer (playerUuid)
SELECT u FROM (
    SELECT titleHolderId AS u FROM FreeholdContract
    UNION SELECT buyerId FROM FreeholdHistory
    UNION SELECT bidderId FROM FreeholdContractBid
    UNION SELECT bidderId FROM FreeholdContractBidPayment
    UNION SELECT offererId FROM FreeholdContractOffer
    UNION SELECT offererId FROM FreeholdContractOfferPayment
    UNION SELECT buyerId FROM SaleFee
    UNION SELECT buyerId FROM PendingRefund
) AS players
WHERE u IS NOT NULL
AND NOT EXISTS (SELECT 1 FROM PersonalParty p WHERE p.playerUuid = u);

-- Numbered above every party there is, so that the base row and its kind row agree on an id.
CREATE TEMPORARY TABLE NewParty (partyId INT PRIMARY KEY, playerUuid UUID NOT NULL);
INSERT INTO NewParty (partyId, playerUuid)
SELECT (SELECT COALESCE(MAX(partyId), 0) FROM Party) + ROW_NUMBER() OVER (ORDER BY playerUuid), playerUuid
FROM NewPlayer;
INSERT INTO Party (partyId, kind) SELECT partyId, 'PERSONAL' FROM NewParty;
INSERT INTO PersonalParty (partyId, playerUuid) SELECT partyId, playerUuid FROM NewParty;
DROP TEMPORARY TABLE NewParty;
DROP TEMPORARY TABLE NewPlayer;

ALTER TABLE FreeholdContract ADD COLUMN titleHolderPartyId INT NULL;
UPDATE FreeholdContract t JOIN PersonalParty p ON p.playerUuid = t.titleHolderId
    SET t.titleHolderPartyId = p.partyId;
CREATE INDEX idx_freehold_contract_title_holder_party ON FreeholdContract (titleHolderPartyId);
ALTER TABLE FreeholdContract ADD CONSTRAINT fk_freehold_contract_title_holder
    FOREIGN KEY (titleHolderPartyId) REFERENCES Party (partyId);
DROP INDEX IF EXISTS idx_freehold_contract_title_holder ON FreeholdContract;
ALTER TABLE FreeholdContract DROP COLUMN titleHolderId;

ALTER TABLE FreeholdHistory ADD COLUMN buyerPartyId INT NULL;
UPDATE FreeholdHistory t JOIN PersonalParty p ON p.playerUuid = t.buyerId
    SET t.buyerPartyId = p.partyId;
CREATE INDEX idx_freehold_history_buyer_party ON FreeholdHistory (buyerPartyId);
ALTER TABLE FreeholdHistory ADD CONSTRAINT fk_freehold_history_buyer
    FOREIGN KEY (buyerPartyId) REFERENCES Party (partyId);
DROP INDEX IF EXISTS idx_freehold_history_buyer ON FreeholdHistory;
ALTER TABLE FreeholdHistory DROP COLUMN buyerId;

ALTER TABLE FreeholdContractBid ADD COLUMN bidderPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractBid t JOIN PersonalParty p ON p.playerUuid = t.bidderId
    SET t.bidderPartyId = p.partyId, t.placedBy = t.bidderId;
ALTER TABLE FreeholdContractBid MODIFY bidderPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractBid
    ADD CONSTRAINT unique_bid_party UNIQUE (freeholdContractAuctionId, bidderPartyId, bidPrice),
    ADD CONSTRAINT fk_bid_bidder FOREIGN KEY (bidderPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractBid DROP INDEX unique_freehold_contract;
ALTER TABLE FreeholdContractBid DROP COLUMN bidderId;

ALTER TABLE FreeholdContractBidPayment ADD COLUMN bidderPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractBidPayment t JOIN PersonalParty p ON p.playerUuid = t.bidderId
    SET t.bidderPartyId = p.partyId, t.placedBy = t.bidderId;
ALTER TABLE FreeholdContractBidPayment MODIFY bidderPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractBidPayment
    ADD CONSTRAINT unique_bid_payment_party UNIQUE (freeholdContractAuctionId, bidderPartyId),
    ADD CONSTRAINT fk_bid_payment_bidder FOREIGN KEY (bidderPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractBidPayment DROP INDEX unique_bid_payment;
ALTER TABLE FreeholdContractBidPayment DROP COLUMN bidderId;

ALTER TABLE FreeholdContractOffer ADD COLUMN offererPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractOffer t JOIN PersonalParty p ON p.playerUuid = t.offererId
    SET t.offererPartyId = p.partyId, t.placedBy = t.offererId;
ALTER TABLE FreeholdContractOffer MODIFY offererPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractOffer
    ADD CONSTRAINT unique_offer_party UNIQUE (realtyRegionId, offererPartyId),
    ADD CONSTRAINT fk_offer_offerer FOREIGN KEY (offererPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractOffer DROP INDEX unique_offer;
DROP INDEX IF EXISTS idx_offer_offerer ON FreeholdContractOffer;
ALTER TABLE FreeholdContractOffer DROP COLUMN offererId;

ALTER TABLE FreeholdContractOfferPayment ADD COLUMN offererPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE FreeholdContractOfferPayment t JOIN PersonalParty p ON p.playerUuid = t.offererId
    SET t.offererPartyId = p.partyId, t.placedBy = t.offererId;
ALTER TABLE FreeholdContractOfferPayment MODIFY offererPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE FreeholdContractOfferPayment
    ADD CONSTRAINT unique_offer_payment_party UNIQUE (realtyRegionId, offererPartyId),
    ADD CONSTRAINT fk_offer_payment_offerer FOREIGN KEY (offererPartyId) REFERENCES Party (partyId);
ALTER TABLE FreeholdContractOfferPayment DROP INDEX unique_payment;
ALTER TABLE FreeholdContractOfferPayment DROP COLUMN offererId;

ALTER TABLE SaleFee ADD COLUMN buyerPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE SaleFee t JOIN PersonalParty p ON p.playerUuid = t.buyerId
    SET t.buyerPartyId = p.partyId, t.placedBy = t.buyerId;
ALTER TABLE SaleFee MODIFY buyerPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE SaleFee ADD CONSTRAINT fk_sale_fee_buyer FOREIGN KEY (buyerPartyId) REFERENCES Party (partyId);
ALTER TABLE SaleFee DROP COLUMN buyerId;

ALTER TABLE PendingRefund ADD COLUMN buyerPartyId INT NULL, ADD COLUMN placedBy UUID NULL;
UPDATE PendingRefund t JOIN PersonalParty p ON p.playerUuid = t.buyerId
    SET t.buyerPartyId = p.partyId, t.placedBy = t.buyerId;
ALTER TABLE PendingRefund MODIFY buyerPartyId INT NOT NULL, MODIFY placedBy UUID NOT NULL;
ALTER TABLE PendingRefund ADD CONSTRAINT fk_pending_refund_buyer FOREIGN KEY (buyerPartyId) REFERENCES Party (partyId);
ALTER TABLE PendingRefund DROP COLUMN buyerId;

-- Who may build on a plot beyond its owner: a firm, one of its roles, or a government account.
-- Players and permission groups stay in WorldGuard's member list, their only record.
CREATE TABLE PlotAccess (
    plotAccessId   INT PRIMARY KEY AUTO_INCREMENT,
    realtyRegionId INT NOT NULL,
    accountId      INT NOT NULL,
    accountKind    ENUM ('BUSINESS','GOVERNMENT') NOT NULL,
    roleName       VARCHAR(64) NOT NULL DEFAULT '',   -- '' means everyone: a unique key treats NULLs as different
    addedBy        UUID NULL,                         -- NULL for the console
    addedAt        DATETIME NOT NULL DEFAULT NOW(),
    UNIQUE (realtyRegionId, accountId, roleName),
    FOREIGN KEY (realtyRegionId) REFERENCES RealtyRegion (realtyRegionId) ON DELETE CASCADE
);

-- The WorldGuard members Realty added because of an entry, so that losing a role removes only them.
CREATE TABLE PlotAccessMember (
    realtyRegionId INT NOT NULL,
    playerUuid     UUID NOT NULL,
    PRIMARY KEY (realtyRegionId, playerUuid),
    FOREIGN KEY (realtyRegionId) REFERENCES RealtyRegion (realtyRegionId) ON DELETE CASCADE
);
