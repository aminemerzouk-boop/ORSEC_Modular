import dz.orsec.core.*;

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Verifies preset logins are opt-in, module-scoped, and confined to the isolated DEMO profile. */
public final class SimulationAccountSeedTest {
    private static final String SIMULATION_PASSWORD = "123456789123";

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static String firstModuleWord(String moduleCode) {
        int separator = moduleCode.indexOf('-');
        return separator < 0 ? moduleCode : moduleCode.substring(0, separator);
    }

    public static void main(String[] args) throws Exception {
        String oldHome = System.getProperty("user.home");
        String oldDemo = System.getProperty("orsec.demo");
        String oldDataset = System.getProperty("orsec.dataset");
        String oldSeed = System.getProperty("orsec.demo.seedModuleAccounts");
        try {
            Path home = Files.createTempDirectory("orsec-simulation-accounts-");
            System.setProperty("user.home", home.toString());
            System.setProperty("orsec.demo", "true");
            System.clearProperty("orsec.dataset");
            System.clearProperty("orsec.demo.seedModuleAccounts");

            ServerHost unseededDemo = new ServerHost(AppPaths.data().resolve("server/state.bin"));
            AccountService accounts = unseededDemo.accountService();
            check(accounts.bootstrapRequired(), "plain DEMO service keeps the local first-admin bootstrap");
            AccountSession existingAdmin = accounts.bootstrap("class-admin", "Class administrator",
                "class-admin-password".toCharArray(), InetAddress.getLoopbackAddress());

            // The Windows simulation launcher opts in; it adds missing module users without replacing
            // accounts that were already created in an older isolated DEMO profile.
            System.setProperty("orsec.demo.seedModuleAccounts", "true");
            ServerHost seededDemo = new ServerHost(AppPaths.data().resolve("server/state.bin"));
            accounts = seededDemo.accountService();
            check(!accounts.bootstrapRequired(), "seeded DEMO profile no longer needs initial bootstrap");
            // Reopening the service must retain the hashed simulation credentials and assignments.
            ServerHost reopenedDemo = new ServerHost(AppPaths.data().resolve("server/state.bin"));
            accounts = reopenedDemo.accountService();
            AccountSession secretariat = accounts.authenticate("secretariat",
                SIMULATION_PASSWORD.toCharArray(), InetAddress.getLoopbackAddress());
            check(secretariat.profile() == SecurityProfile.ADMINISTRATEUR,
                "the secretariat simulation account can administer demo accounts");
            check(accounts.isActiveAdministrator(existingAdmin), "an existing simulation administrator remains active");

            Set<String> expected = new HashSet<>();
            for (ModuleCatalog.Module module : ModuleCatalog.modules()) {
                expected.add(firstModuleWord(module.code()));
            }
            check(expected.size() == ModuleCatalog.modules().size(), "first-word module usernames are unique");
            Set<String> actual = new HashSet<>();
            Set<String> allUsernames = new HashSet<>();
            for (AccountService.AccountSummary row : accounts.listAccounts(secretariat)) {
                allUsernames.add(row.username());
                if (expected.contains(row.username())) actual.add(row.username());
            }
            check(actual.equals(expected), "every module first-word username has a provisioned account");

            for (ModuleCatalog.Module module : ModuleCatalog.modules()) {
                String username = firstModuleWord(module.code());
                AccountSession login = accounts.authenticate(username, SIMULATION_PASSWORD.toCharArray(),
                    InetAddress.getLoopbackAddress());
                check(login.modules().equals(List.of(module.code())),
                    username + " account is restricted to its matching module " + module.code());
                check(ModuleCatalog.canOpenModule(login.withModuleContext(module.code()), module.code()),
                    username + " account can open its module");
                if (!username.equals(module.code())) {
                    check(!allUsernames.contains(module.code()),
                        module.code() + " is not also provisioned as a full-slug username");
                }
                SecurityProfile expectedProfile = module.code().equals(ModuleCatalog.GENERAL_SECRETARIAT)
                    ? SecurityProfile.ADMINISTRATEUR : SecurityProfile.RESPONSABLE_CRISE;
                check(login.profile() == expectedProfile, module.code() + " account uses the intended simulation profile");
            }

            // The ordinary launcher leaves the normal profile empty for a user-chosen local bootstrap.
            Path normalHome = Files.createTempDirectory("orsec-normal-accounts-");
            System.setProperty("user.home", normalHome.toString());
            System.clearProperty("orsec.demo");
            System.clearProperty("orsec.dataset");
            System.clearProperty("orsec.demo.seedModuleAccounts");
            ServerHost normal = new ServerHost(AppPaths.data().resolve("server/state.bin"));
            check(normal.accountService().bootstrapRequired(), "normal service has no preset module credentials");
            AccountSession normalAdmin = normal.accountService().bootstrap("my-admin", "My administrator",
                "my-own-normal-password".toCharArray(), InetAddress.getLoopbackAddress());
            check(normalAdmin.profile() == SecurityProfile.ADMINISTRATEUR,
                "normal administrator is created through the existing local bootstrap");
            check(normal.accountService().listAccounts(normalAdmin).size() == 1,
                "normal profile contains only the administrator the user created");
            System.out.println("PASS: isolated opt-in seeds 14 module accounts; normal bootstrap remains user-chosen");
        } finally {
            restore("user.home", oldHome);
            restore("orsec.demo", oldDemo);
            restore("orsec.dataset", oldDataset);
            restore("orsec.demo.seedModuleAccounts", oldSeed);
        }
    }

    private static void restore(String key, String value) {
        if (value == null) System.clearProperty(key);
        else System.setProperty(key, value);
    }
}
