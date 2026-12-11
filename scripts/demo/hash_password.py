"""Print a BCrypt cost-12 hash of a password entered privately; never save plaintext."""
import bcrypt
from common import password

if __name__ == "__main__":
    print(bcrypt.hashpw(password().encode(), bcrypt.gensalt(rounds=12)).decode())
