# Writes OUTPUT, a header with the git SHA of SOURCE_DIR and whether tracked files have changes, for
# native_build_info() and common_git_sha(). The file only changes when they do, so an unchanged checkout doesn't
# recompile anything
find_package(Git QUIET)
set(SHA "unknown")
set(DIRTY 0)
if (GIT_FOUND)
    execute_process(COMMAND ${GIT_EXECUTABLE} rev-parse HEAD WORKING_DIRECTORY ${SOURCE_DIR}
            OUTPUT_VARIABLE SHA OUTPUT_STRIP_TRAILING_WHITESPACE RESULT_VARIABLE RESULT ERROR_QUIET)
    if (NOT RESULT EQUAL 0)
        set(SHA "unknown")
    endif ()
    execute_process(COMMAND ${GIT_EXECUTABLE} status --porcelain --untracked-files=no WORKING_DIRECTORY ${SOURCE_DIR}
            OUTPUT_VARIABLE CHANGES OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
    if (NOT "${CHANGES}" STREQUAL "")
        set(DIRTY 1)
    endif ()
endif ()
set(TEXT "#define BOOFCPP_GIT_SHA \"${SHA}\"\n#define BOOFCPP_GIT_DIRTY ${DIRTY}\n")
if (EXISTS ${OUTPUT})
    file(READ ${OUTPUT} OLD)
endif ()
if (NOT "${OLD}" STREQUAL "${TEXT}")
    file(WRITE ${OUTPUT} "${TEXT}")
endif ()
