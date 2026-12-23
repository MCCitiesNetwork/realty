package io.github.md5sha256.realty.economy;

import io.github.md5sha256.realty.party.FirmStaff;
import io.paradaux.business.api.BusinessApi;
import io.paradaux.business.api.FirmApi;
import io.paradaux.business.api.RoleApi;
import io.paradaux.business.api.StaffApi;
import io.paradaux.business.model.Firm;
import io.paradaux.business.model.FirmEmployee;
import io.paradaux.business.model.FirmRole;
import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

@ExtendWith(MockitoExtension.class)
class BusinessFirmStaffTest {

    private static final int ACCOUNT = 7;
    private static final int FIRM = 3;
    private static final UUID PROPRIETOR = UUID.randomUUID();
    private static final UUID EMPLOYEE = UUID.randomUUID();

    @Mock
    private Server server;
    @Mock
    private PluginManager plugins;
    @Mock
    private ServicesManager services;
    @Mock
    private BusinessApi business;
    @Mock
    private FirmApi firms;
    @Mock
    private StaffApi staff;

    private FirmStaff firmStaff;

    @BeforeEach
    void setUp() {
        Mockito.lenient().when(server.getPluginManager()).thenReturn(plugins);
        Mockito.lenient().when(server.getServicesManager()).thenReturn(services);
        Mockito.lenient().when(plugins.isPluginEnabled("Business")).thenReturn(true);
        Mockito.lenient().when(services.load(BusinessApi.class)).thenReturn(business);
        Mockito.lenient().when(business.firms()).thenReturn(firms);
        Mockito.lenient().when(business.staff()).thenReturn(staff);
        firmStaff = new BusinessFirmStaff(server);
    }

    @Test
    void aFirmsAccount_givesItsProprietorAndEachEmployeesRole() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(false));
        Mockito.when(staff.getEmployees(FIRM)).thenReturn(List.of(employee(true)));

        Assertions.assertEquals(
                new FirmStaff.Result.Staff(FIRM, false, PROPRIETOR, Map.of(EMPLOYEE, "Architect"), "Acme"),
                firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void theName_isReadWithoutTheStaff() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(false));

        Assertions.assertEquals(Optional.of("Acme"), firmStaff.name(ACCOUNT));
        Assertions.assertEquals(Optional.empty(), firmStaff.name(ACCOUNT + 1));
        Mockito.verifyNoInteractions(staff);
    }

    @Test
    void theName_isEmptyWithoutBusiness() {
        Mockito.when(plugins.isPluginEnabled("Business")).thenReturn(false);

        Assertions.assertEquals(Optional.empty(), firmStaff.name(ACCOUNT));
        Mockito.verifyNoInteractions(services);
    }

    @Test
    void aFormerEmployee_isLeftOut() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(false));
        Mockito.when(staff.getEmployees(FIRM)).thenReturn(List.of(employee(false)));

        Assertions.assertEquals(new FirmStaff.Result.Staff(FIRM, false, PROPRIETOR, Map.of(), "Acme"),
                firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void aDisbandedFirmStillLinked_saysSoAndHasNoStaff() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenReturn(firm(true));

        Assertions.assertEquals(new FirmStaff.Result.Staff(FIRM, true, PROPRIETOR, Map.of(), "Acme"),
                firmStaff.forAccount(ACCOUNT));
        Mockito.verifyNoInteractions(staff);
    }

    @Test
    void anAccountNoFirmHas_isNoFirm() {
        Assertions.assertEquals(new FirmStaff.Result.NoFirm(), firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void businessNotEnabled_isUnavailableAndNeverNamesItsApi() {
        Mockito.when(plugins.isPluginEnabled("Business")).thenReturn(false);

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
        Mockito.verifyNoInteractions(services);
    }

    @Test
    void businessWithNoApiRegistered_isUnavailable() {
        Mockito.when(services.load(BusinessApi.class)).thenReturn(null);

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void businessThatThrows_isUnavailableRatherThanNoFirm() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenThrow(new IllegalStateException("database down"));

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void anOlderBusinessWithoutTheMethod_isUnavailable() {
        Mockito.when(firms.getFirmByAccountId(ACCOUNT)).thenThrow(new NoSuchMethodError("getFirmByAccountId"));

        Assertions.assertInstanceOf(FirmStaff.Result.Unavailable.class, firmStaff.forAccount(ACCOUNT));
    }

    @Test
    void aFirmsRoles_areGivenAsItWritesThem() {
        RoleApi roles = Mockito.mock(RoleApi.class);
        Mockito.when(business.roles()).thenReturn(roles);
        Mockito.when(roles.getRoles(FIRM)).thenReturn(List.of(new FirmRole(FIRM, "Proprietor", 0),
                new FirmRole(FIRM, "Site Architect", 1)));

        Assertions.assertEquals(Optional.of(Set.of("Proprietor", "Site Architect")), firmStaff.roles(FIRM));
    }

    @Test
    void rolesThatCannotBeRead_areEmptyRatherThanNone() {
        Mockito.when(server.getLogger()).thenReturn(Logger.getAnonymousLogger());
        Mockito.when(business.roles()).thenThrow(new IllegalStateException("database down"));
        Assertions.assertEquals(Optional.empty(), firmStaff.roles(FIRM));

        Mockito.when(plugins.isPluginEnabled("Business")).thenReturn(false);
        Assertions.assertEquals(Optional.empty(), firmStaff.roles(FIRM));
    }

    private static Firm firm(boolean archived) {
        return new Firm(FIRM, "Acme", PROPRIETOR, null, null, ACCOUNT, archived, null, null);
    }

    private static FirmEmployee employee(boolean current) {
        return new FirmEmployee(FIRM, EMPLOYEE, "Architect", null, null, PROPRIETOR, null, current);
    }
}
