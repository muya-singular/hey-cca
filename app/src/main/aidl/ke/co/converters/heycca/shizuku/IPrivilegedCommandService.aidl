package ke.co.converters.heycca.shizuku;

interface IPrivilegedCommandService {
    String reboot() = 1;
    void destroy() = 16777114;
}
