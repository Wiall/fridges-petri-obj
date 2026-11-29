package fridges;

public final class RunAll {
    public static void main(String[] args) throws Exception {
        String[] none = {};
        step("TransientMain");
        TransientMain.main(none);
        step("VerificationMain");
        VerificationMain.main(none);
        step("BaseCaseMain");
        BaseCaseMain.main(none);
        step("AnovaMain");
        AnovaMain.main(none);
        step("GridMain");
        GridMain.main(none);
    }

    private static void step(String name) {
        System.out.println("=== " + name);
    }
}
