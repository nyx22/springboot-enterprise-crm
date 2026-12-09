package site.easy.to.build.crm.dto;

public class JwtLoginResponse {

    private String token;
    private long expiresIn;

    public JwtLoginResponse() {
    }

    public JwtLoginResponse(String token, long expiresIn) {
        this.token = token;
        this.expiresIn = expiresIn;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public long getExpiresIn() {
        return expiresIn;
    }

    public void setExpiresIn(long expiresIn) {
        this.expiresIn = expiresIn;
    }
}