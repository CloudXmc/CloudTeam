import java.sql.Driver;

public final class JdbcDriverVerification {

    public static void main(String[] args) throws Exception {
        Class<?> type = Class.forName("org.mariadb.jdbc.Driver");
        Driver driver = (Driver) type.getDeclaredConstructor().newInstance();
        if (!driver.acceptsURL("jdbc:mariadb://127.0.0.1:3306/cloudteam")) {
            throw new AssertionError("MariaDB 驱动不接受 MySQL 协议 URL");
        }
        System.out.println("MariaDB driver OK");
    }
}
