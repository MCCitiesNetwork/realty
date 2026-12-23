import { describe, expect, it } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { AppRoutes } from "../../router";
import { PartyScreen } from "./PartyScreen";
import type { AppConfig } from "../../config";
import { acme, world } from "../../test-support/fixtures";
import { failure, queriesTo, stubClient, type Query } from "../../test-support/stubClient";

const config: AppConfig = { apiBaseUrl: "", map: { baseUrl: "", ids: {} }, logoUrl: "", currency: "", visibleWorlds: [] };

const PATH = "/v1/parties/{kind}/{id}/regions";

const holdings = (query: Query) => ({
  player: acme, page: 1, pageSize: 20, totalCount: 2, totalPages: 1,
  ...(query.category
    ? { regions: [{ worldGuardRegionId: "hq", world }] }
    : {
      owned: [{ worldGuardRegionId: "hq", world }],
      authority: [],
      landlord: [{ worldGuardRegionId: "flat_9", world }],
      rented: [],
    }),
});

describe("PartyScreen", () => {
  it("names the firm and lists what it holds and lets", async () => {
    const { client, get } = stubClient({ [PATH]: holdings });
    render(<MemoryRouter><PartyScreen client={client} kind="business" id="7" /></MemoryRouter>);

    expect(await screen.findByRole("heading", { level: 1, name: "Acme (business)" })).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "hq" })).toHaveAttribute("href", "/region/world/hq");
    expect(screen.getByRole("link", { name: "flat_9" })).toBeInTheDocument();
    expect((get.mock.calls[0][1] as { params: { path: unknown } }).params.path).toEqual({ kind: "business", id: "7" });
  });

  it("asks for one part, and offers no renting, which only a player does", async () => {
    const { client, get } = stubClient({ [PATH]: holdings });
    render(<MemoryRouter><PartyScreen client={client} kind="business" id="7" /></MemoryRouter>);
    await screen.findByRole("link", { name: "flat_9" });

    expect(screen.queryByRole("radio", { name: "Renting" })).toBeNull();
    fireEvent.click(screen.getByRole("radio", { name: "Owned" }));
    await waitFor(() => expect(queriesTo(get, PATH).at(-1)).toMatchObject({ category: "owned" }));
  });

  it("says so when there is no such account", async () => {
    const { client } = stubClient({ [PATH]: failure(404, "PARTY_NOT_FOUND") });
    render(<MemoryRouter><PartyScreen client={client} kind="business" id="7" /></MemoryRouter>);
    expect(await screen.findByText("There is no such owner")).toBeInTheDocument();
  });

  it("is reached at /parties/kind/id", async () => {
    const { client } = stubClient({ [PATH]: holdings });
    render(
      <MemoryRouter initialEntries={["/parties/business/7"]}>
        <AppRoutes client={client} config={config} />
      </MemoryRouter>,
    );
    expect(await screen.findByRole("heading", { level: 1, name: "Acme (business)" })).toBeInTheDocument();
  });
});
