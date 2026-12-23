package io.github.md5sha256.realty.localisation;

public final class MessageKeys {

    private MessageKeys() {}

    // error
    public static final String ERROR_NO_REGION = "error.no-region";
    public static final String ERROR_DEFAULT_PARTY_UNRESOLVED = "error.default-party-unresolved";

    // common
    public static final String COMMON_PLAYER_NOT_FOUND = "common.player-not-found";
    public static final String COMMON_PLAYERS_ONLY = "common.players-only";
    public static final String COMMON_NO_PERMISSION = "common.no-permission";
    public static final String COMMON_ERROR = "common.error";
    public static final String COMMON_ACTION_CANCELLED = "common.action-cancelled";

    // party
    public static final String PARTY_NOTICE = "party.notice";
    public static final String PARTY_UNKNOWN_ACCOUNT = "party.unknown-account";
    public static final String PARTY_ACCOUNT_AMBIGUOUS = "party.account-ambiguous";
    public static final String PARTY_ARCHIVED_ACCOUNT = "party.archived-account";
    public static final String PARTY_TYPE_MISMATCH = "party.type-mismatch";
    public static final String PARTY_REQUIRES_AUTHORIZATION = "party.requires-authorization";
    public static final String PARTY_REQUIRES_TREASURY = "party.requires-treasury";
    public static final String PARTY_GROUP_NOT_MAPPED = "party.group-not-mapped";
    public static final String PARTY_NOT_ALLOWED_TO_REASSIGN = "party.not-allowed-to-reassign";
    public static final String PARTY_NOT_ALLOWED_TO_ASSIGN = "party.not-allowed-to-assign";
    public static final String PARTY_UNKNOWN_PREFIX = "party.unknown-prefix";
    public static final String PARTY_NAME_NOT_ID = "party.name-not-id";
    public static final String PARTY_UNCLOSED_QUOTE = "party.unclosed-quote";
    public static final String PARTY_EMPTY_NAME = "party.empty-name";
    public static final String PARTY_PERSONAL_ACCOUNT_ID = "party.personal-account-id";
    public static final String PARTY_AMBIGUOUS_NAME = "party.ambiguous-name";
    public static final String PARTY_OFFERER_NEEDS_PREFIX = "party.offerer-needs-prefix";
    public static final String PARTY_NOT_FOUND = "party.not-found";
    public static final String PARTY_INVALID_ID = "party.invalid-id";
    public static final String SYNC_STARTED = "sync.started";
    public static final String SYNC_FINISHED = "sync.finished";
    public static final String SYNC_PROBLEM = "sync.problem";

    public static final String ACCESS_UNKNOWN_ROLE = "access.unknown-role";
    public static final String ACCESS_NAME_NEEDS_PREFIX = "access.name-needs-prefix";
    public static final String ACCESS_ROLE_NEEDS_PREFIX = "access.role-needs-prefix";
    public static final String ACCESS_BUSINESS_REQUIRED = "access.business-required";

    public static final String PARTY_HOLDING_ACCOUNT = "party.holding-account";
    public static final String PARTY_UNKNOWN_ID = "party.unknown-id";
    public static final String PARTY_NOT_ACCEPTED = "party.not-accepted";
    public static final String PARTY_PLAYER_NOT_FOUND = "party.player-not-found";
    public static final String PARTY_CONSOLE_NEEDS_ID = "party.console-needs-id";

    // group
    public static final String GROUP_MAPPED = "group.mapped";
    public static final String GROUP_UNMAPPED = "group.unmapped";
    public static final String GROUP_NOT_MAPPED = "group.not-mapped";
    public static final String GROUP_STILL_IN_USE = "group.still-in-use";
    public static final String GROUP_MONEY_MOVING = "group.money-moving";
    public static final String GROUP_LIST_ENTRY = "group.list-entry";
    public static final String GROUP_LIST_EMPTY = "group.list-empty";

    // accept-offer
    public static final String ACCEPT_OFFER_SUCCESS = "accept-offer.success";
    public static final String ACCEPT_OFFER_NO_OFFER = "accept-offer.no-offer";
    public static final String ACCEPT_OFFER_AUCTION_EXISTS = "accept-offer.auction-exists";
    public static final String ACCEPT_OFFER_ALREADY_ACCEPTED = "accept-offer.already-accepted";
    public static final String ACCEPT_OFFER_INSERT_FAILED = "accept-offer.insert-failed";
    public static final String ACCEPT_OFFER_NOT_SANCTIONED = "accept-offer.not-sanctioned";
    public static final String ACCEPT_OFFER_ERROR = "accept-offer.error";

    // add
    public static final String ADD_CHECK_PERMISSIONS_ERROR = "add.check-permissions-error";
    public static final String ADD_NO_PERMISSION = "add.no-permission";
    public static final String ADD_SUCCESS = "add.success";
    public static final String ADD_SUCCESS_STAFF = "add.success-staff";
    public static final String ADD_SUCCESS_ROLE = "add.success-role";
    public static final String ADD_SUCCESS_GOVERNMENT = "add.success-government";
    public static final String ADD_SUCCESS_GROUP = "add.success-group";
    public static final String ADD_ALREADY_ADDED = "add.already-added";
    public static final String ADD_NOT_REGISTERED = "add.not-registered";

    // agent-invite
    public static final String AGENT_INVITE_SUCCESS = "agent-invite.success";
    public static final String AGENT_INVITE_ALREADY_INVITED = "agent-invite.already-invited";
    public static final String AGENT_INVITE_ALREADY_AGENT = "agent-invite.already-agent";
    public static final String AGENT_INVITE_NOT_TITLEHOLDER = "agent-invite.not-titleholder";
    public static final String AGENT_INVITE_IS_TITLEHOLDER = "agent-invite.is-titleholder";
    public static final String AGENT_INVITE_IS_AUTHORITY = "agent-invite.is-authority";
    public static final String AGENT_INVITE_NO_FREEHOLD = "agent-invite.no-freehold";
    public static final String AGENT_INVITE_ERROR = "agent-invite.error";

    // agent-invite-accept
    public static final String AGENT_INVITE_ACCEPT_SUCCESS = "agent-invite-accept.success";
    public static final String AGENT_INVITE_ACCEPT_NOT_FOUND = "agent-invite-accept.not-found";
    public static final String AGENT_INVITE_ACCEPT_ALREADY_AGENT = "agent-invite-accept.already-agent";
    public static final String AGENT_INVITE_ACCEPT_IS_TITLEHOLDER = "agent-invite-accept.is-titleholder";
    public static final String AGENT_INVITE_ACCEPT_IS_AUTHORITY = "agent-invite-accept.is-authority";
    public static final String AGENT_INVITE_ACCEPT_ERROR = "agent-invite-accept.error";

    // agent-invite-reject
    public static final String AGENT_INVITE_REJECT_SUCCESS = "agent-invite-reject.success";
    public static final String AGENT_INVITE_REJECT_NOT_FOUND = "agent-invite-reject.not-found";
    public static final String AGENT_INVITE_REJECT_ERROR = "agent-invite-reject.error";

    // agent-invite-withdraw
    public static final String AGENT_INVITE_WITHDRAW_SUCCESS = "agent-invite-withdraw.success";
    public static final String AGENT_INVITE_WITHDRAW_NOT_FOUND = "agent-invite-withdraw.not-found";
    public static final String AGENT_INVITE_WITHDRAW_ERROR = "agent-invite-withdraw.error";

    // agent-invite notifications
    public static final String NOTIFICATION_AGENT_INVITED = "notification.agent-invited";
    public static final String NOTIFICATION_AGENT_INVITE_ACCEPTED = "notification.agent-invite-accepted";
    public static final String NOTIFICATION_AGENT_INVITE_REJECTED = "notification.agent-invite-rejected";
    public static final String NOTIFICATION_AGENT_INVITE_WITHDRAWN = "notification.agent-invite-withdrawn";
    public static final String NOTIFICATION_AGENT_REMOVED = "notification.agent-removed";

    // agent-remove
    public static final String AGENT_REMOVE_SUCCESS = "agent-remove.success";
    public static final String AGENT_REMOVE_NOT_FOUND = "agent-remove.not-found";
    public static final String AGENT_REMOVE_ERROR = "agent-remove.error";

    // auction
    public static final String AUCTION_SUCCESS = "auction.success";
    public static final String AUCTION_NOT_SANCTIONED = "auction.not-sanctioned";
    public static final String AUCTION_NO_FREEHOLD_CONTRACT = "auction.no-freehold-contract";
    public static final String AUCTION_OFFERS_EXIST = "auction.offers-exist";
    public static final String AUCTION_ERROR = "auction.error";

    // auction-info
    public static final String AUCTION_INFO_HEADER = "auction-info.header";
    public static final String AUCTION_INFO_NO_AUCTION = "auction-info.no-auction";
    public static final String AUCTION_INFO_DETAILS = "auction-info.details";
    public static final String AUCTION_INFO_ERROR = "auction-info.error";

    // bid
    public static final String BID_NO_AUCTION = "bid.no-auction";
    public static final String BID_BIDDING_CLOSED = "bid.bidding-closed";
    public static final String BID_IS_OWNER = "bid.is-owner";
    public static final String BID_TOO_LOW_MINIMUM = "bid.too-low-minimum";
    public static final String BID_TOO_LOW_CURRENT = "bid.too-low-current";
    public static final String BID_ALREADY_HIGHEST = "bid.already-highest";
    public static final String BID_SUCCESS = "bid.success";
    public static final String BID_ERROR = "bid.error";

    // buy
    public static final String BUY_ERROR = "buy.error";
    public static final String BUY_NO_FREEHOLD_CONTRACT = "buy.no-freehold-contract";
    public static final String BUY_NOT_FOR_SALE = "buy.not-for-sale";
    public static final String BUY_IS_AUTHORITY = "buy.is-authority";
    public static final String BUY_IS_TITLE_HOLDER = "buy.is-title-holder";
    public static final String BUY_INSUFFICIENT_FUNDS = "buy.insufficient-funds";
    public static final String BUY_PAYMENT_FAILED = "buy.payment-failed";
    public static final String BUY_SUCCESS = "buy.success";
    public static final String BUY_TRANSFER_FAILED = "buy.transfer-failed";

    // buy-as
    public static final String BUY_AS_NOT_ALLOWED = "buy-as.not-allowed";
    public static final String BUY_AS_NOT_ANOTHER_PLAYER = "buy-as.not-another-player";
    public static final String BUY_AS_HINT = "buy-as.hint";

    // cancel-auction
    public static final String CANCEL_AUCTION_NO_AUCTION = "cancel-auction.no-auction";
    public static final String CANCEL_AUCTION_NO_PERMISSION = "cancel-auction.no-permission";
    public static final String CANCEL_AUCTION_SUCCESS = "cancel-auction.success";
    public static final String CANCEL_AUCTION_ERROR = "cancel-auction.error";

    // create
    public static final String CREATE_LEASEHOLD_SUCCESS = "create.leasehold-success";
    public static final String CREATE_FREEHOLD_SUCCESS = "create.freehold-success";
    public static final String CREATE_ALREADY_REGISTERED = "create.already-registered";
    public static final String CREATE_REGION_EXISTS = "create.region-exists";
    public static final String CREATE_INVALID_NAME = "create.invalid-name";
    public static final String CREATE_INCOMPLETE_SELECTION = "create.incomplete-selection";
    public static final String CREATE_ERROR = "create.error";

    // register-freehold
    public static final String REGISTER_FREEHOLD_SUCCESS = "register-freehold.success";
    public static final String REGISTER_FREEHOLD_ALREADY_REGISTERED = "register-freehold.already-registered";
    public static final String REGISTER_FREEHOLD_ERROR = "register-freehold.error";

    // register-rental
    public static final String REGISTER_RENTAL_SUCCESS = "register-rental.success";
    public static final String REGISTER_RENTAL_ALREADY_REGISTERED = "register-rental.already-registered";
    public static final String REGISTER_RENTAL_ERROR = "register-rental.error";

    // delete
    public static final String DELETE_NOT_REGISTERED = "delete.not-registered";
    public static final String DELETE_WORLDGUARD_SAVE_ERROR = "delete.worldguard-save-error";
    public static final String DELETE_SUCCESS = "delete.success";
    public static final String DELETE_ERROR = "delete.error";

    // Rename
    public static final String RENAME_SUCCESS = "rename.success";
    public static final String RENAME_LEFT_GROUPED_PROFILE = "rename.left-grouped-profile";
    public static final String RENAME_INVALID_NAME = "rename.invalid-name";
    public static final String RENAME_SAME_NAME = "rename.same-name";
    public static final String RENAME_NAME_TAKEN = "rename.name-taken";
    public static final String RENAME_NOT_REGISTERED = "rename.not-registered";
    public static final String RENAME_NOT_AUTHORIZED = "rename.not-authorized";
    public static final String RENAME_UNSUPPORTED_REGION = "rename.unsupported-region";
    public static final String RENAME_CAPTURE_RUNNING = "rename.capture-running";
    public static final String RENAME_WORLDGUARD_SAVE_ERROR = "rename.worldguard-save-error";
    public static final String RENAME_ERROR = "rename.error";

    public static final String REDEFINE_SUCCESS = "redefine.success";
    public static final String REDEFINE_CAPTURE_REMOVED = "redefine.capture-removed";
    public static final String REDEFINE_WORLDGUARD_SAVE_ERROR = "redefine.worldguard-save-error";
    public static final String REDEFINE_NO_SELECTION = "redefine.no-selection";
    public static final String REDEFINE_UNSUPPORTED_SELECTION = "redefine.unsupported-selection";
    public static final String REDEFINE_WRONG_WORLD = "redefine.wrong-world";
    public static final String REDEFINE_SAME_SHAPE = "redefine.same-shape";
    public static final String REDEFINE_TOO_SMALL = "redefine.too-small";
    public static final String REDEFINE_OUTSIDE_PARENT = "redefine.outside-parent";
    public static final String REDEFINE_OVERLAPS_SIBLING = "redefine.overlaps-sibling";
    public static final String REDEFINE_CHILD_OUTSIDE = "redefine.child-outside";
    public static final String REDEFINE_NOT_REGISTERED = "redefine.not-registered";
    public static final String REDEFINE_NOT_AUTHORIZED = "redefine.not-authorized";
    public static final String REDEFINE_OCCUPIED = "redefine.occupied";
    public static final String REDEFINE_UNSUPPORTED_REGION = "redefine.unsupported-region";
    public static final String REDEFINE_CAPTURE_RUNNING = "redefine.capture-running";
    public static final String REDEFINE_ERROR = "redefine.error";

    // help
    public static final String HELP_MAIN = "help.main";
    public static final String HELP_UNKNOWN_CATEGORY = "help.unknown-category";
    public static final String HELP_BASICS = "help.basics";
    public static final String HELP_MANAGEMENT = "help.management";
    public static final String HELP_OFFERS = "help.offers";
    public static final String HELP_AUCTIONS = "help.auctions";
    public static final String HELP_ADMIN = "help.admin";

    // history
    public static final String HISTORY_HEADER = "history.header";
    public static final String HISTORY_NO_RESULTS = "history.no-results";
    public static final String HISTORY_FOOTER = "history.footer";
    public static final String HISTORY_PREVIOUS = "history.previous";
    public static final String HISTORY_NEXT = "history.next";
    public static final String HISTORY_INVALID_PAGE = "history.invalid-page";
    public static final String HISTORY_ERROR = "history.error";

    // history per-event-type entry messages
    public static final String HISTORY_EVENT_BUY = "history.event.buy";
    public static final String HISTORY_EVENT_AUCTION_BUY = "history.event.auction-buy";
    public static final String HISTORY_EVENT_OFFER_BUY = "history.event.offer-buy";
    public static final String HISTORY_EVENT_AGENT_ADD = "history.event.agent-add";
    public static final String HISTORY_EVENT_AGENT_REMOVE = "history.event.agent-remove";
    public static final String HISTORY_EVENT_RENT = "history.event.rent";
    public static final String HISTORY_EVENT_UNRENT = "history.event.unrent";
    public static final String HISTORY_EVENT_RENEW = "history.event.renew";
    public static final String HISTORY_EVENT_LEASEHOLD_EXPIRY = "history.event.leasehold-expiry";
    public static final String HISTORY_EVENT_SET_PRICE_FREEHOLD = "history.event.set-price-freehold";
    public static final String HISTORY_EVENT_SET_PRICE_LEASEHOLD = "history.event.set-price-leasehold";
    public static final String HISTORY_EVENT_UNSET_PRICE = "history.event.unset-price";
    public static final String HISTORY_EVENT_SET_TITLEHOLDER = "history.event.set-titleholder";
    public static final String HISTORY_EVENT_UNSET_TITLEHOLDER = "history.event.unset-titleholder";
    public static final String HISTORY_EVENT_SET_DURATION = "history.event.set-duration";
    public static final String HISTORY_EVENT_SET_LANDLORD = "history.event.set-landlord";
    public static final String HISTORY_EVENT_SET_TENANT = "history.event.set-tenant";
    public static final String HISTORY_EVENT_UNSET_TENANT = "history.event.unset-tenant";
    public static final String HISTORY_EVENT_SET_MAX_EXTENSIONS = "history.event.set-max-extensions";
    // Event types without a constant here get their history.event.* key derived from the event name
    // by HistoryCommand.deriveEventMessageKey; those keys are defined in messages.yml.

    // info
    public static final String INFO_HEADER = "info.header";
    public static final String INFO_NO_CONTRACTS = "info.no-contracts";
    public static final String INFO_SOLD = "info.sold";
    public static final String INFO_FOR_SALE = "info.for-sale";
    public static final String INFO_LEASEHOLD = "info.leasehold";
    public static final String INFO_AUCTION_ACTIVE = "info.auction-active";
    public static final String INFO_TAGS = "info.tags";
    public static final String INFO_ERROR = "info.error";

    // list
    public static final String LIST_PLAYERS_ONLY = "list.players-only";
    public static final String LIST_NO_REGIONS = "list.no-regions";
    public static final String LIST_INVALID_PAGE = "list.invalid-page";
    public static final String LIST_HEADER = "list.header";
    public static final String LIST_CATEGORY = "list.category";
    public static final String LIST_LABEL_OWNED = "list.label-owned";
    public static final String LIST_LABEL_AUTHORITY = "list.label-authority";
    public static final String LIST_LABEL_LANDLORD = "list.label-landlord";
    public static final String LIST_LABEL_RENTED = "list.label-rented";
    public static final String LIST_ENTRY = "list.entry";
    public static final String LIST_RENTED_ENTRY = "list.rented-entry";
    public static final String LIST_FOOTER = "list.footer";
    public static final String LIST_PREVIOUS = "list.previous";
    public static final String LIST_NEXT = "list.next";
    public static final String LIST_ERROR = "list.error";

    // offer
    public static final String OFFER_SUCCESS = "offer.success";
    public static final String OFFER_NO_FREEHOLD_CONTRACT = "offer.no-freehold-contract";
    public static final String OFFER_NOT_ACCEPTING = "offer.not-accepting";
    public static final String OFFER_IS_OWNER = "offer.is-owner";
    public static final String OFFER_ALREADY_HAS_OFFER = "offer.already-has-offer";
    public static final String OFFER_AUCTION_EXISTS = "offer.auction-exists";
    public static final String OFFER_INSERT_FAILED = "offer.insert-failed";
    public static final String OFFER_ERROR = "offer.error";

    // offers-inbound
    public static final String OFFERS_INBOUND_NO_OFFERS = "offers-inbound.no-offers";
    public static final String OFFERS_INBOUND_HEADER = "offers-inbound.header";
    public static final String OFFERS_INBOUND_ENTRY = "offers-inbound.entry";
    public static final String OFFERS_INBOUND_ENTRY_HELD_BY = "offers-inbound.entry-held-by";
    public static final String OFFERS_INBOUND_ERROR = "offers-inbound.error";

    // offers-list
    public static final String OFFERS_LIST_NO_OFFERS = "offers-list.no-offers";
    public static final String OFFERS_LIST_HEADER = "offers-list.header";
    public static final String OFFERS_LIST_ENTRY = "offers-list.entry";
    public static final String OFFERS_LIST_ENTRY_AS = "offers-list.entry-as";
    public static final String OFFERS_LIST_ERROR = "offers-list.error";

    // pay-bid
    public static final String PAY_BID_INSUFFICIENT_FUNDS = "pay-bid.insufficient-funds";
    public static final String PAY_BID_PAYMENT_FAILED = "pay-bid.payment-failed";
    public static final String PAY_BID_SUCCESS = "pay-bid.success";
    public static final String PAY_BID_FULLY_PAID = "pay-bid.fully-paid";
    public static final String PAY_BID_NO_PAYMENT_RECORD = "pay-bid.no-payment-record";
    public static final String PAY_BID_PAYMENT_EXPIRED = "pay-bid.payment-expired";
    public static final String PAY_BID_EXCEEDS_OWED = "pay-bid.exceeds-owed";
    public static final String PAY_BID_ERROR = "pay-bid.error";
    public static final String PAY_BID_TRANSFER_FAILED = "pay-bid.transfer-failed";
    public static final String PAY_BID_TRANSFER_SUCCESS = "pay-bid.transfer-success";
    public static final String PAY_FINALIZE_PENDING = "pay.finalize-pending";
    public static final String PAY_FINALIZE_PENDING_PAID_TO_SELLER = "pay.finalize-pending-paid-to-seller";
    public static final String PAY_INVALID_AMOUNT = "pay.invalid-amount";
    public static final String PAY_HOLDING_PAUSED = "pay.holding-paused";
    public static final String PAY_DEADLINE_UNKNOWN = "pay.deadline-unknown";

    // pay-offer
    public static final String PAY_OFFER_INSUFFICIENT_FUNDS = "pay-offer.insufficient-funds";
    public static final String PAY_OFFER_PAYMENT_FAILED = "pay-offer.payment-failed";
    public static final String PAY_OFFER_SUCCESS = "pay-offer.success";
    public static final String PAY_OFFER_FULLY_PAID = "pay-offer.fully-paid";
    public static final String PAY_OFFER_NO_PAYMENT_RECORD = "pay-offer.no-payment-record";
    public static final String PAY_OFFER_PAYMENT_EXPIRED = "pay-offer.payment-expired";
    public static final String PAY_OFFER_EXCEEDS_OWED = "pay-offer.exceeds-owed";
    public static final String PAY_OFFER_ERROR = "pay-offer.error";
    public static final String PAY_OFFER_TRANSFER_FAILED = "pay-offer.transfer-failed";
    public static final String PAY_OFFER_TRANSFER_SUCCESS = "pay-offer.transfer-success";

    // reject-offer
    public static final String REJECT_OFFER_SUCCESS = "reject-offer.success";
    public static final String REJECT_OFFER_ALL_SUCCESS = "reject-offer.all-success";
    public static final String REJECT_OFFER_NO_OFFER = "reject-offer.no-offer";
    public static final String REJECT_OFFER_NOT_SANCTIONED = "reject-offer.not-sanctioned";
    public static final String REJECT_OFFER_NO_FREEHOLD_CONTRACT = "reject-offer.no-freehold-contract";
    public static final String REJECT_OFFER_ACCEPTED = "reject-offer.accepted";
    public static final String REJECT_OFFER_ERROR = "reject-offer.error";

    // toggle-offers
    public static final String TOGGLE_OFFERS_SUCCESS = "toggle-offers.success";
    public static final String TOGGLE_OFFERS_NO_CHANGE = "toggle-offers.no-change";
    public static final String TOGGLE_OFFERS_NOT_SANCTIONED = "toggle-offers.not-sanctioned";
    public static final String TOGGLE_OFFERS_NO_FREEHOLD_CONTRACT = "toggle-offers.no-freehold-contract";
    public static final String TOGGLE_OFFERS_UPDATE_FAILED = "toggle-offers.update-failed";
    public static final String TOGGLE_OFFERS_ERROR = "toggle-offers.error";

    // reload
    public static final String RELOAD_SUCCESS = "reload.success";
    public static final String RELOAD_ERROR = "reload.error";

    // module
    public static final String MODULE_LIST_HEADER = "module.list-header";
    public static final String MODULE_LIST_ENTRY = "module.list-entry";
    public static final String MODULE_LIST_EMPTY = "module.list-empty";
    public static final String MODULE_RELOAD_SUCCESS = "module.reload-success";
    public static final String MODULE_RELOAD_ERROR = "module.reload-error";

    // remove
    public static final String REMOVE_CHECK_PERMISSIONS_ERROR = "remove.check-permissions-error";
    public static final String REMOVE_NO_PERMISSION = "remove.no-permission";
    public static final String REMOVE_SUCCESS = "remove.success";
    public static final String REMOVE_SUCCESS_STAFF = "remove.success-staff";
    public static final String REMOVE_SUCCESS_ROLE = "remove.success-role";
    public static final String REMOVE_SUCCESS_GOVERNMENT = "remove.success-government";
    public static final String REMOVE_SUCCESS_GROUP = "remove.success-group";
    public static final String REMOVE_UNCONFIRMED = "remove.unconfirmed";
    public static final String REMOVE_NOT_FOUND = "remove.not-found";
    public static final String REMOVE_HELD_THROUGH_ENTRY = "remove.held-through-entry";

    // extend
    public static final String EXTEND_SUCCESS = "extend.success";
    public static final String EXTEND_NO_LEASEHOLD_CONTRACT = "extend.no-leasehold-contract";
    public static final String EXTEND_NOT_TENANT = "extend.not-tenant";
    public static final String EXTEND_NO_EXTENSIONS = "extend.no-extensions";
    public static final String EXTEND_UPDATE_FAILED = "extend.update-failed";
    public static final String EXTEND_INSUFFICIENT_FUNDS = "extend.insufficient-funds";
    public static final String EXTEND_PAYMENT_FAILED = "extend.payment-failed";
    public static final String EXTEND_TERMINATING = "extend.terminating";
    public static final String EXTEND_ERROR = "extend.error";

    // unrent
    public static final String UNRENT_SUCCESS = "unrent.success";
    public static final String UNRENT_NO_LEASEHOLD_CONTRACT = "unrent.no-leasehold-contract";
    public static final String UNRENT_NOT_TENANT = "unrent.not-tenant";
    public static final String UNRENT_TERMINATING = "unrent.terminating";
    public static final String UNRENT_UPDATE_FAILED = "unrent.update-failed";
    public static final String UNRENT_REFUND_FAILED = "unrent.refund-failed";
    public static final String UNRENT_ERROR = "unrent.error";

    // rent
    public static final String RENT_SUCCESS = "rent.success";
    public static final String RENT_NO_LEASEHOLD_CONTRACT = "rent.no-leasehold-contract";
    public static final String RENT_IS_LANDLORD = "rent.is-landlord";
    public static final String RENT_ALREADY_OCCUPIED = "rent.already-occupied";
    public static final String RENT_UPDATE_FAILED = "rent.update-failed";
    public static final String RENT_INSUFFICIENT_FUNDS = "rent.insufficient-funds";
    public static final String RENT_PAYMENT_FAILED = "rent.payment-failed";
    public static final String RENT_NOT_ACCEPTING_TENANTS = "rent.not-accepting-tenants";
    public static final String RENT_ERROR = "rent.error";

    // rentable
    public static final String RENTABLE_ENABLED = "rentable.enabled";
    public static final String RENTABLE_DISABLED = "rentable.disabled";
    public static final String RENTABLE_ALREADY_ENABLED = "rentable.already-enabled";
    public static final String RENTABLE_ALREADY_DISABLED = "rentable.already-disabled";
    public static final String RENTABLE_NO_LEASEHOLD_CONTRACT = "rentable.no-leasehold-contract";
    public static final String RENTABLE_NOT_LANDLORD = "rentable.not-landlord";
    public static final String RENTABLE_UPDATE_FAILED = "rentable.update-failed";
    public static final String RENTABLE_ERROR = "rentable.error";

    // schematic
    public static final String SCHEMATIC_STARTED = "schematic.started";
    public static final String SCHEMATIC_CAPTURED = "schematic.captured";
    public static final String SCHEMATIC_COOLDOWN = "schematic.cooldown";
    public static final String SCHEMATIC_FAILED = "schematic.failed";
    public static final String SCHEMATIC_ABORTED = "schematic.aborted";
    public static final String SCHEMATIC_NOT_REGISTERED = "schematic.not-registered";
    public static final String SCHEMATIC_FORCE_NO_PERMISSION = "schematic.force-no-permission";
    public static final String SCHEMATIC_NO_PERMISSION = "schematic.no-permission";
    public static final String SCHEMATIC_TOO_LARGE = "schematic.too-large";
    public static final String SCHEMATIC_ALREADY_RUNNING = "schematic.already-running";

    // set (shared)
    public static final String SET_NO_PERMISSION = "set.no-permission";
    public static final String SET_CHECK_PERMISSIONS_ERROR = "set.check-permissions-error";
    public static final String SET_RENTED_NEEDS_NOW = "set.rented-needs-now";
    public static final String SET_RENTED_NO_NOW_PERMISSION = "set.rented-no-now-permission";
    public static final String SET_UNLIMITED_NEEDS_NOW = "set.unlimited-needs-now";
    public static final String SET_CONSOLE_NEEDS_NOW = "set.console-needs-now";
    public static final String SET_JUST_RENTED = "set.just-rented";
    public static final String SET_JUST_VACATED = "set.just-vacated";

    // leasehold
    public static final String LEASEHOLD_EXTENSIONS_ABOVE_CAP = "leasehold.extensions-above-cap";
    public static final String LEASEHOLD_EXTENSIONS_UNLIMITED_NOT_ALLOWED =
            "leasehold.extensions-unlimited-not-allowed";

    // set-duration
    public static final String SET_DURATION_SUCCESS = "set-duration.success";
    public static final String SET_DURATION_NO_LEASEHOLD_CONTRACT = "set-duration.no-leasehold-contract";
    public static final String SET_DURATION_UPDATE_FAILED = "set-duration.update-failed";
    public static final String SET_DURATION_ERROR = "set-duration.error";

    // set-maxextensions
    public static final String SET_MAX_EXTENSIONS_SUCCESS = "set-maxextensions.success";
    public static final String SET_MAX_EXTENSIONS_NO_LEASEHOLD_CONTRACT = "set-maxextensions.no-leasehold-contract";
    public static final String SET_MAX_EXTENSIONS_BELOW_CURRENT = "set-maxextensions.below-current";
    public static final String SET_MAX_EXTENSIONS_UPDATE_FAILED = "set-maxextensions.update-failed";
    public static final String SET_MAX_EXTENSIONS_ERROR = "set-maxextensions.error";

    // set-landlord
    public static final String SET_LANDLORD_SUCCESS = "set-landlord.success";
    public static final String SET_LANDLORD_NO_LEASEHOLD_CONTRACT = "set-landlord.no-leasehold-contract";
    public static final String SET_LANDLORD_UPDATE_FAILED = "set-landlord.update-failed";
    public static final String SET_LANDLORD_ERROR = "set-landlord.error";
    public static final String SET_LANDLORD_ALREADY_LANDLORD = "set-landlord.already-landlord";

    // set-price
    public static final String SET_PRICE_SUCCESS = "set-price.success";
    public static final String SET_PRICE_NO_CONTRACT = "set-price.no-contract";
    public static final String SET_PRICE_AUCTION_EXISTS = "set-price.auction-exists";
    public static final String SET_PRICE_OFFER_PAYMENT_IN_PROGRESS = "set-price.offer-payment-in-progress";
    public static final String SET_PRICE_BID_PAYMENT_IN_PROGRESS = "set-price.bid-payment-in-progress";
    public static final String SET_PRICE_UPDATE_FAILED = "set-price.update-failed";
    public static final String SET_PRICE_ERROR = "set-price.error";

    // set-tenant
    public static final String SET_TENANT_SUCCESS = "set-tenant.success";
    public static final String SET_TENANT_NO_LEASEHOLD_CONTRACT = "set-tenant.no-leasehold-contract";
    public static final String SET_TENANT_UPDATE_FAILED = "set-tenant.update-failed";
    public static final String SET_TENANT_ERROR = "set-tenant.error";
    public static final String SET_TENANT_ALREADY_TENANT = "set-tenant.already-tenant";

    // set-authority
    public static final String SET_AUTHORITY_SUCCESS = "set-authority.success";
    public static final String SET_AUTHORITY_NO_FREEHOLD_CONTRACT = "set-authority.no-freehold-contract";
    public static final String SET_AUTHORITY_UPDATE_FAILED = "set-authority.update-failed";

    // set-titleholder
    public static final String SET_TITLEHOLDER_NOT_ALLOWED_TO_GIVE = "set-titleholder.not-allowed-to-give";
    public static final String SET_TITLEHOLDER_SUCCESS = "set-titleholder.success";
    public static final String SET_TITLEHOLDER_NO_FREEHOLD_CONTRACT = "set-titleholder.no-freehold-contract";
    public static final String SET_TITLEHOLDER_UPDATE_FAILED = "set-titleholder.update-failed";
    public static final String SET_TITLEHOLDER_ERROR = "set-titleholder.error";
    public static final String SET_TITLEHOLDER_ALREADY_TITLEHOLDER = "set-titleholder.already-titleholder";
    public static final String SET_TITLEHOLDER_SALE_IN_PAYMENT = "set-titleholder.sale-in-payment";

    // transfer
    public static final String TRANSFER_NOT_ALLOWED_TO_GIVE = "transfer.not-allowed-to-give";
    public static final String TRANSFER_SUCCESS = "transfer.success";
    public static final String TRANSFER_NO_FREEHOLD_CONTRACT = "transfer.no-freehold-contract";
    public static final String TRANSFER_UPDATE_FAILED = "transfer.update-failed";
    public static final String TRANSFER_ERROR = "transfer.error";
    public static final String TRANSFER_NO_PERMISSION = "transfer.no-permission";
    public static final String TRANSFER_ALREADY_TITLEHOLDER = "transfer.already-titleholder";
    public static final String TRANSFER_SALE_IN_PAYMENT = "transfer.sale-in-payment";

    // unset (shared)
    public static final String UNSET_NO_PERMISSION = "unset.no-permission";
    public static final String UNSET_CHECK_PERMISSIONS_ERROR = "unset.check-permissions-error";

    // unset-price
    public static final String UNSET_PRICE_SUCCESS = "unset-price.success";
    public static final String UNSET_PRICE_NO_FREEHOLD_CONTRACT = "unset-price.no-freehold-contract";
    public static final String UNSET_PRICE_OFFER_PAYMENT_IN_PROGRESS = "unset-price.offer-payment-in-progress";
    public static final String UNSET_PRICE_BID_PAYMENT_IN_PROGRESS = "unset-price.bid-payment-in-progress";
    public static final String UNSET_PRICE_UPDATE_FAILED = "unset-price.update-failed";
    public static final String UNSET_PRICE_ERROR = "unset-price.error";

    // unset-tenant
    public static final String UNSET_TENANT_SUCCESS = "unset-tenant.success";
    public static final String UNSET_TENANT_NO_LEASEHOLD_CONTRACT = "unset-tenant.no-leasehold-contract";
    public static final String UNSET_TENANT_UPDATE_FAILED = "unset-tenant.update-failed";
    public static final String UNSET_TENANT_ERROR = "unset-tenant.error";
    public static final String UNSET_TENANT_NO_TENANT = "unset-tenant.no-tenant";

    // unset-titleholder
    public static final String UNSET_TITLEHOLDER_SUCCESS = "unset-titleholder.success";
    public static final String UNSET_TITLEHOLDER_NO_FREEHOLD_CONTRACT = "unset-titleholder.no-freehold-contract";
    public static final String UNSET_TITLEHOLDER_UPDATE_FAILED = "unset-titleholder.update-failed";
    public static final String UNSET_TITLEHOLDER_ERROR = "unset-titleholder.error";
    public static final String UNSET_TITLEHOLDER_NO_TITLEHOLDER = "unset-titleholder.no-titleholder";
    public static final String UNSET_TITLEHOLDER_SALE_IN_PAYMENT = "unset-titleholder.sale-in-payment";

    // withdraw-offer
    public static final String WITHDRAW_OFFER_NO_OFFER = "withdraw-offer.no-offer";
    public static final String WITHDRAW_OFFER_ACCEPTED = "withdraw-offer.accepted";
    public static final String WITHDRAW_OFFER_SUCCESS = "withdraw-offer.success";
    public static final String WITHDRAW_OFFER_ERROR = "withdraw-offer.error";

    // subregion
    public static final String SUBREGION_CREATE_SUCCESS = "subregion.create-success";
    public static final String SUBREGION_CREATE_ERROR = "subregion.create-error";
    public static final String SUBREGION_REGION_EXISTS = "subregion.region-exists";
    public static final String SUBREGION_INVALID_NAME = "subregion.invalid-name";
    public static final String SUBREGION_NO_FREEHOLD = "subregion.no-freehold";
    public static final String SUBREGION_PARENT_TITLE_CHANGED = "subregion.parent-title-changed";
    public static final String SUBREGION_NOT_TITLEHOLDER = "subregion.not-titleholder";
    public static final String SUBREGION_EXCEEDS_BOUNDS = "subregion.exceeds-bounds";
    public static final String SUBREGION_OVERLAPS_SIBLING = "subregion.overlaps-sibling";
    public static final String SUBREGION_TOO_SMALL = "subregion.too-small";
    public static final String SUBREGION_TAG_BLACKLISTED = "subregion.tag-blacklisted";
    public static final String SUBREGION_WAND_GIVEN = "subregion.wand-given";
    public static final String SUBREGION_DELETE_CONFIRM_VACANT = "subregion.delete.confirm-vacant";
    public static final String SUBREGION_DELETE_CONFIRM_RENTED = "subregion.delete.confirm-rented";
    public static final String SUBREGION_DELETE_CONFIRM_LINK = "subregion.delete.confirm-link";
    public static final String SUBREGION_DELETE_SUCCESS = "subregion.delete.success";
    public static final String SUBREGION_DELETE_SCHEDULED = "subregion.delete.scheduled";
    public static final String SUBREGION_DELETE_SCHEDULED_EXISTING = "subregion.delete.scheduled-existing";
    public static final String SUBREGION_DELETE_ALREADY_SCHEDULED = "subregion.delete.already-scheduled";
    public static final String SUBREGION_DELETE_TERMINATED_NOT_MARKED = "subregion.delete.terminated-not-marked";
    public static final String SUBREGION_DELETE_CANCELLED = "subregion.delete.cancelled";
    public static final String SUBREGION_DELETE_CANCEL_TERMINATION_LINK = "subregion.delete.cancel-termination-link";
    public static final String SUBREGION_DELETE_NOT_SCHEDULED = "subregion.delete.not-scheduled";
    public static final String SUBREGION_DELETE_NOT_SUBREGION = "subregion.delete.not-subregion";
    public static final String SUBREGION_DELETE_NOT_AUTHORIZED = "subregion.delete.not-authorized";
    public static final String SUBREGION_DELETE_CHANGED = "subregion.delete.changed";
    public static final String SUBREGION_DELETE_WORLDGUARD_SAVE_ERROR = "subregion.delete.worldguard-save-error";
    public static final String SUBREGION_DELETE_ERROR = "subregion.delete.error";
    public static final String SUBREGION_SELECTION_CLEARED = "subregion.selection-cleared";
    public static final String SUBREGION_NOTHING_TO_CLEAR = "subregion.nothing-to-clear";
    public static final String SUBREGION_HINT_PLACE = "subregion.hint-place";
    public static final String SUBREGION_HINT_READY = "subregion.hint-ready";
    public static final String SUBREGION_SELECTION_INCOMPLETE = "subregion.selection-incomplete";
    public static final String SUBREGION_NO_PARENT_CANDIDATES = "subregion.no-parent-candidates";
    public static final String SUBREGION_PARENT_OUTSIDE = "subregion.parent-outside";
    public static final String SUBREGION_PARENT_NOT_FREEHOLD = "subregion.parent-not-freehold";

    // teleport
    public static final String TP_SUCCESS = "tp.success";
    public static final String TP_NO_SAFE_LOCATION = "tp.no-safe-location";
    public static final String TP_ERROR = "tp.error";

    // sign
    public static final String SIGN_PLACE_SUCCESS = "sign.place-success";
    public static final String SIGN_PLACE_NOT_A_SIGN = "sign.place-not-a-sign";
    public static final String SIGN_PLACE_NOT_REGISTERED = "sign.place-not-registered";
    public static final String SIGN_PLACE_NOT_LANDLORD = "sign.place-not-landlord";
    public static final String SIGN_PLACE_NO_BUILD_ACCESS = "sign.place-no-build-access";
    public static final String SIGN_PLACE_ALREADY_REGISTERED = "sign.place-already-registered";
    public static final String SIGN_PLACE_ERROR = "sign.place-error";
    public static final String SIGN_REMOVE_SUCCESS = "sign.remove-success";
    public static final String SIGN_REMOVE_NOT_A_SIGN = "sign.remove-not-a-sign";
    public static final String SIGN_REMOVE_NOT_REGISTERED = "sign.remove-not-registered";
    public static final String SIGN_REMOVE_ERROR = "sign.remove-error";
    public static final String SIGN_LIST_HEADER = "sign.list-header";
    public static final String SIGN_LIST_ENTRY = "sign.list-entry";
    public static final String SIGN_LIST_NO_SIGNS = "sign.list-no-signs";
    public static final String SIGN_LIST_ERROR = "sign.list-error";

    // notification
    public static final String NOTIFICATION_OFFER_PLACED = "notification.offer-placed";
    public static final String NOTIFICATION_OFFER_ACCEPTED = "notification.offer-accepted";
    public static final String NOTIFICATION_OFFER_REJECTED = "notification.offer-rejected";
    public static final String NOTIFICATION_OFFER_WITHDRAWN = "notification.offer-withdrawn";
    public static final String NOTIFICATION_OWNERSHIP_TRANSFERRED = "notification.ownership-transferred";
    public static final String NOTIFICATION_OUTBID = "notification.outbid";
    public static final String NOTIFICATION_AUCTION_CANCELLED = "notification.auction-cancelled";
    public static final String NOTIFICATION_AUCTION_WON = "notification.auction-won";
    public static final String NOTIFICATION_AUCTION_ENDED_NO_BIDS = "notification.auction-ended-no-bids";
    public static final String NOTIFICATION_REGION_BOUGHT = "notification.region-bought";
    public static final String NOTIFICATION_REGION_RENTED = "notification.region-rented";
    public static final String NOTIFICATION_BID_PAYMENT_EXPIRED_OLD_RULES = "notification.bid-payment-expired-old-rules";
    public static final String NOTIFICATION_OFFER_PAYMENT_EXPIRED_OLD_RULES =
            "notification.offer-payment-expired-old-rules";
    public static final String NOTIFICATION_BID_PAYMENT_EXPIRED_NOTHING_PAID =
            "notification.bid-payment-expired-nothing-paid";
    public static final String NOTIFICATION_OFFER_PAYMENT_EXPIRED_NOTHING_PAID =
            "notification.offer-payment-expired-nothing-paid";
    public static final String NOTIFICATION_BID_PAYMENT_EXPIRED_REFUNDED = "notification.bid-payment-expired-refunded";
    public static final String NOTIFICATION_OFFER_PAYMENT_EXPIRED_REFUNDED =
            "notification.offer-payment-expired-refunded";
    public static final String NOTIFICATION_BID_REFUND_PENDING = "notification.bid-refund-pending";
    public static final String NOTIFICATION_OFFER_REFUND_PENDING = "notification.offer-refund-pending";
    public static final String NOTIFICATION_LEASEHOLD_EXPIRED = "notification.leasehold-expired";
    public static final String NOTIFICATION_LEASEHOLD_EXPIRED_LANDLORD = "notification.leasehold-expired-landlord";
    public static final String NOTIFICATION_REGION_UNRENTED = "notification.region-unrented";
    public static final String NOTIFICATION_MODIFY_PROPOSED_LANDLORD = "notification.modify-proposed-landlord";
    public static final String NOTIFICATION_MODIFY_PROPOSED_TENANT = "notification.modify-proposed-tenant";
    public static final String NOTIFICATION_MODIFY_ACCEPTED = "notification.modify-accepted";
    public static final String NOTIFICATION_MODIFY_REJECTED = "notification.modify-rejected";
    public static final String NOTIFICATION_MODIFY_WITHDRAWN = "notification.modify-withdrawn";
    public static final String NOTIFICATION_TERMINATION_SCHEDULED_TENANT = "notification.termination-scheduled-tenant";
    public static final String NOTIFICATION_TERMINATION_SUBREGION_REMOVED = "notification.termination-subregion-removed";
    public static final String NOTIFICATION_SUBREGION_DELETED = "notification.subregion-deleted";
    public static final String NOTIFICATION_REGION_RENAMED = "notification.region-renamed";
    public static final String NOTIFICATION_REGION_REDEFINED = "notification.region-redefined";
    public static final String NOTIFICATION_TERMINATION_SCHEDULED_LANDLORD = "notification.termination-scheduled-landlord";
    public static final String NOTIFICATION_TERMINATION_CANCELLED = "notification.termination-cancelled";
    public static final String NOTIFICATION_LEASEHOLD_TERMINATED_TENANT = "notification.leasehold-terminated-tenant";
    public static final String NOTIFICATION_LEASEHOLD_TERMINATED_LANDLORD = "notification.leasehold-terminated-landlord";

    // modify
    public static final String MODIFY_PROPOSE_SUCCESS_LANDLORD = "modify.propose-success-landlord";
    public static final String MODIFY_PROPOSE_SUCCESS_TENANT = "modify.propose-success-tenant";
    public static final String MODIFY_NO_LEASEHOLD_CONTRACT = "modify.no-leasehold-contract";
    public static final String MODIFY_TERMINATING = "modify.terminating";
    public static final String MODIFY_NOT_AUTHORIZED = "modify.not-authorized";
    public static final String MODIFY_NOT_LANDLORD = "modify.not-landlord";
    public static final String MODIFY_EXTENSIONS_ABOVE_CAP = "modify.extensions-above-cap";
    public static final String MODIFY_UPDATE_FAILED = "modify.update-failed";
    public static final String MODIFY_ERROR = "modify.error";
    public static final String MODIFY_ACCEPT_SUCCESS = "modify.accept-success";
    public static final String MODIFY_REJECT_SUCCESS = "modify.reject-success";
    public static final String MODIFY_WITHDRAW_SUCCESS = "modify.withdraw-success";
    public static final String MODIFY_NO_PENDING_PROPOSAL = "modify.no-pending-proposal";
    public static final String MODIFY_NOT_TENANT_PROPOSAL = "modify.not-tenant-proposal";
    public static final String MODIFY_NOT_PROPOSER = "modify.not-proposer";
    public static final String MODIFY_INBOX_HEADER = "modify.inbox-header";
    public static final String MODIFY_INBOX_ENTRY = "modify.inbox-entry";
    public static final String MODIFY_INBOX_NONE = "modify.inbox-none";
    public static final String MODIFY_OUTBOX_HEADER = "modify.outbox-header";
    public static final String MODIFY_OUTBOX_ENTRY = "modify.outbox-entry";
    public static final String MODIFY_OUTBOX_NONE = "modify.outbox-none";
    public static final String MODIFY_STATUS_ACTIVE = "modify.status-active";
    public static final String MODIFY_STATUS_AWAITING = "modify.status-awaiting";
    public static final String MODIFY_CHANGE_PRICE = "modify.change-price";
    public static final String MODIFY_CHANGE_DURATION = "modify.change-duration";
    public static final String MODIFY_CHANGE_MAX_EXTENSIONS = "modify.change-max-extensions";
    public static final String MODIFY_CHANGES_NONE = "modify.changes-none";

    // terminate
    public static final String TERMINATE_SUCCESS = "terminate.success";
    public static final String TERMINATE_SUCCESS_CHARGED = "terminate.success-charged";
    public static final String TERMINATE_NO_LEASEHOLD_CONTRACT = "terminate.no-leasehold-contract";
    public static final String TERMINATE_NOT_OCCUPIED = "terminate.not-occupied";
    public static final String TERMINATE_ALREADY_TERMINATING = "terminate.already-terminating";
    public static final String TERMINATE_NOT_AUTHORIZED = "terminate.not-authorized";
    public static final String TERMINATE_NOW_NO_PERMISSION = "terminate.now-no-permission";
    public static final String TERMINATE_INSUFFICIENT_FUNDS = "terminate.insufficient-funds";
    public static final String TERMINATE_PAYMENT_FAILED = "terminate.payment-failed";
    public static final String TERMINATE_UPDATE_FAILED = "terminate.update-failed";
    public static final String TERMINATE_ERROR = "terminate.error";
    public static final String TERMINATE_CANCEL_SUCCESS = "terminate.cancel-success";
    public static final String TERMINATE_CANCEL_DELETE_MARK = "terminate.cancel-delete-mark";
    public static final String TERMINATE_CANCEL_NO_LEASEHOLD_CONTRACT = "terminate.cancel-no-leasehold-contract";
    public static final String TERMINATE_CANCEL_NOT_TERMINATING = "terminate.cancel-not-terminating";
    public static final String TERMINATE_CANCEL_NOT_AUTHORIZED = "terminate.cancel-not-authorized";
    public static final String TERMINATE_CANCEL_UPDATE_FAILED = "terminate.cancel-update-failed";
    public static final String TERMINATE_CANCEL_ERROR = "terminate.cancel-error";

    // set (leasehold authorization)
    public static final String SET_NOT_LANDLORD = "set.not-landlord";

    // search
    public static final String SEARCH_HEADER = "search.header";
    public static final String SEARCH_ENTRY = "search.entry";
    public static final String SEARCH_FOOTER = "search.footer";
    public static final String SEARCH_PREVIOUS = "search.previous";
    public static final String SEARCH_NEXT = "search.next";
    public static final String SEARCH_NO_RESULTS = "search.no-results";
    public static final String SEARCH_INVALID_PAGE = "search.invalid-page";
    public static final String SEARCH_INVALID_TYPE = "search.invalid-type";
    public static final String SEARCH_ERROR = "search.error";

    // cleanup-tags
    public static final String CLEANUP_TAGS_SUCCESS = "cleanup-tags.success";
    public static final String CLEANUP_TAGS_NONE = "cleanup-tags.none";
    public static final String CLEANUP_TAGS_ERROR = "cleanup-tags.error";

    // tag
    public static final String TAG_UNKNOWN = "tag.unknown";
    public static final String TAG_ADD_SUCCESS = "tag.add-success";
    public static final String TAG_ADD_ALREADY_TAGGED = "tag.add-already-tagged";
    public static final String TAG_ADD_FAILED = "tag.add-failed";
    public static final String TAG_ADD_NOT_REGISTERED = "tag.add-not-registered";
    public static final String TAG_REMOVE_SUCCESS = "tag.remove-success";
    public static final String TAG_REMOVE_NOT_FOUND = "tag.remove-not-found";
    public static final String TAG_LIST_HEADER = "tag.list-header";
    public static final String TAG_LIST_ENTRY = "tag.list-entry";
    public static final String TAG_LIST_NONE = "tag.list-none";
    public static final String TAG_CLEAR_SUCCESS = "tag.clear-success";
    public static final String TAG_CLEAR_NONE = "tag.clear-none";
    public static final String TAG_ERROR = "tag.error";

    // sale fees: breakdowns
    public static final String FEES_BREAKDOWN_HEADER_BID = "fees.breakdown.header-bid";
    public static final String FEES_BREAKDOWN_HEADER_OFFER = "fees.breakdown.header-offer";
    public static final String FEES_BREAKDOWN_HEADER_BUY = "fees.breakdown.header-buy";
    public static final String FEES_BREAKDOWN_PRICE = "fees.breakdown.price";
    public static final String FEES_BREAKDOWN_BUYER_LINE = "fees.breakdown.buyer-line";
    public static final String FEES_BREAKDOWN_LEVY_LINE = "fees.breakdown.levy-line";
    public static final String FEES_BREAKDOWN_TOTAL = "fees.breakdown.total";
    public static final String FEES_BREAKDOWN_SELLER_PAYS = "fees.breakdown.seller-pays";
    public static final String FEES_BREAKDOWN_AGENT_IF_ACCEPTS = "fees.breakdown.agent-if-accepts";
    public static final String FEES_BREAKDOWN_SELLER_LINE = "fees.breakdown.seller-line";
    public static final String BUY_CONFIRM_FEES = "buy.confirm-fees";
    public static final String BUY_TOTAL_CHANGED = "buy.total-changed";
    public static final String OFFER_NO_HOLDING_ACCOUNT = "offer.no-holding-account";
    public static final String INFO_FEES = "info.fees";
    public static final String INFO_FEE_ENTRY = "info.fee-entry";
    public static final String INFO_FEE_ENTRY_PENDING = "info.fee-entry-pending";
    public static final String INFO_FEES_NONE = "info.fees-none";

    // sale fees: notifications
    public static final String NOTIFICATION_SALE_PAYOUT = "notification.sale-payout";
    public static final String NOTIFICATION_SALE_PROCEEDS = "notification.sale-proceeds";
    public static final String NOTIFICATION_SALE_PROCEEDS_NO_FEES = "notification.sale-proceeds-no-fees";
    public static final String NOTIFICATION_FIRM_CLOSED = "notification.firm-closed";
    public static final String NOTIFICATION_REFUND_PAID = "notification.refund-paid";
    public static final String NOTIFICATION_FEE_AWAITING_APPROVAL = "notification.fee-awaiting-approval";

    // fee
    public static final String FEE_SET = "fee.set";
    public static final String FEE_SET_AWAITING_APPROVAL = "fee.set-awaiting-approval";
    public static final String FEE_NO_FREEHOLD = "fee.no-freehold";
    public static final String FEE_NOT_ALLOWED = "fee.not-allowed";
    public static final String FEE_NOT_AUTHORITY_MANAGER = "fee.not-authority-manager";
    public static final String FEE_NO_CHANGE = "fee.no-change";
    public static final String FEE_SALE_OPEN = "fee.sale-open";
    public static final String FEE_REMOVED = "fee.removed";
    public static final String FEE_NO_FEE = "fee.no-fee";
    public static final String FEE_APPROVED = "fee.approved";
    public static final String FEE_REJECTED = "fee.rejected";
    public static final String FEE_NOT_SELLER = "fee.not-seller";
    public static final String FEE_NO_PENDING_FEE = "fee.no-pending-fee";
    public static final String FEE_LIST_HEADER = "fee.list-header";
    public static final String FEE_LIST_ENTRY = "fee.list-entry";
    public static final String FEE_LIST_ENTRY_PENDING = "fee.list-entry-pending";
    public static final String FEE_LIST_EMPTY = "fee.list-empty";
    public static final String FEE_ERROR = "fee.error";

    // levy
    public static final String LEVY_SET = "levy.set";
    public static final String LEVY_SET_ALL = "levy.set-all";
    public static final String LEVY_CLEARED = "levy.cleared";
    public static final String LEVY_CLEARED_ALL = "levy.cleared-all";
    public static final String LEVY_NO_FREEHOLD = "levy.no-freehold";
    public static final String LEVY_NOT_AUTHORITY_MANAGER = "levy.not-authority-manager";
    public static final String LEVY_UNKNOWN = "levy.unknown";
    public static final String LEVY_WRONG_AUTHORITY_KIND = "levy.wrong-authority-kind";
    public static final String LEVY_NO_CHANGE = "levy.no-change";
    public static final String LEVY_SALE_OPEN = "levy.sale-open";
    public static final String LEVY_AUTHORITY_SALE_OPEN_UNPINNABLE = "levy.authority-sale-open-unpinnable";
    public static final String LEVY_PINNED = "levy.pinned";
    public static final String LEVY_PINNED_ONE = "levy.pinned-one";
    public static final String LEVY_NEEDS_AUTHORITY = "levy.needs-authority";
    public static final String LEVY_LIST_HEADER = "levy.list-header";
    public static final String LEVY_LIST_ENTRY = "levy.list-entry";
    public static final String LEVY_LIST_EMPTY = "levy.list-empty";
    public static final String LEVY_ERROR = "levy.error";
}
