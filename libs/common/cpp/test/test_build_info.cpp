#include "gtest/gtest.h"
#include "testing_utils.h"
#include "boofcv/build_info.h"

#include <string>

using namespace std;
using namespace boofcv;

class BuildInfoTest : public boofcv::BoofCPPTest {};

/// A git SHA is 40 lowercase hexadecimal digits
TEST_F(BuildInfoTest, common_git_sha) {
    string sha = common_git_sha();
    if (sha == "unknown")
        return;
    ASSERT_EQ(40u, sha.size());
    for (char c : sha)
        EXPECT_TRUE((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')) << sha;
}
