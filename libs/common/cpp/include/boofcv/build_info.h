#ifndef BOOFCPP_BUILD_INFO_H
#define BOOFCPP_BUILD_INFO_H

namespace boofcv
{
    /// Git SHA of the source the common library was built from, or "unknown". It's compiled into the library, where
    /// publishing searches for it, so a native jar can't have a common library from another commit
    const char* common_git_sha();
}

#endif
