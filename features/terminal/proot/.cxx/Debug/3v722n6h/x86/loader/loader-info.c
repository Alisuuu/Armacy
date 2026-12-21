#include <unistd.h>
#include "arch.h"
#ifdef HAS_POKEDATA_WORKAROUND
const ssize_t offset_to_pokedata_workaround = (ssize_t)(0 - 0xa0000000);
#endif
