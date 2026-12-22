import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { RegionAccess } from "./RegionAccess";
import { acme, alice, bob } from "../../test-support/fixtures";
import { stubClient } from "../../test-support/stubClient";

const nobody = { players: [], playerNames: [], groups: [] };

const renderAccess = (titleHolder: React.ComponentProps<typeof RegionAccess>["titleHolder"], members: object) => {
  const { client } = stubClient({ "/v1/region/members": { owners: nobody, members: nobody, access: [], ...members } });
  render(
    <MemoryRouter>
      <RegionAccess client={client} world="world" region="plot_a" titleHolder={titleHolder} />
    </MemoryRouter>,
  );
};

describe("RegionAccess", () => {
  it("lists the accounts and roles let in, as they are typed in game", async () => {
    renderAccess(alice, { access: ["bus:Acme/Architect", "gov:Interior"] });
    expect(await screen.findByText("bus:Acme/Architect")).toBeInTheDocument();
    expect(screen.getByText("gov:Interior")).toBeInTheDocument();
  });

  it("leaves the accounts out when none is let in", async () => {
    renderAccess(alice, {});
    expect(await screen.findByText("Members")).toBeInTheDocument();
    expect(screen.queryByText("Accounts")).toBeNull();
  });

  it("still shows the lists of a realty-rest that does not send the accounts", async () => {
    renderAccess(alice, { access: undefined, members: { ...nobody, players: [bob] } });
    expect(await screen.findByText("Members")).toBeInTheDocument();
    expect(screen.queryByText("Accounts")).toBeNull();
  });

  it("says an account's people are not shown, rather than that there are none", async () => {
    renderAccess(acme, { members: { ...nobody, players: [bob] } });
    expect(await screen.findByText("The people of Acme (business) are not shown.")).toBeInTheDocument();
    expect(screen.queryByText("Nobody")).toBeNull();
  });

  it("still says nobody on a plot that no account holds", async () => {
    renderAccess(null, { members: { ...nobody, players: [bob] } });
    expect(await screen.findByText("Nobody")).toBeInTheDocument();
    expect(screen.queryByText(/not shown/)).toBeNull();
  });

  it("says nobody of a group's plot without owners, since a group's players are not left out", async () => {
    renderAccess({ kind: "group", id: "police", name: "police" }, { members: { ...nobody, players: [bob] } });
    expect(await screen.findByText("Nobody")).toBeInTheDocument();
  });
});
