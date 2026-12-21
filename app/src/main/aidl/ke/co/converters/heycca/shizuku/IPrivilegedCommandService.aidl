package ke.co.converters.heycca.shizuku;

interface IPrivilegedCommandService {
    String reboot();
    void destroy() = 16777114;
}
